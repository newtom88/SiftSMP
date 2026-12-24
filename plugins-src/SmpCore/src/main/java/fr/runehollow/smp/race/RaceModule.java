package fr.runehollow.smp.race;

import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.hardcore.Soul;
import fr.runehollow.smp.staff.StaffModule;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.teleport.TeleportModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Messages;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Une race par vie : choisie à l'arrivée, perdue à la mort, rechoisie après une résurrection.
 * Tant que le choix n'est pas fait, le joueur est figé et invulnérable.
 */
public final class RaceModule implements Listener {

    private final HardcoreModule hardcore;
    private final TeleportModule teleport;
    private final Attempts attempts;
    private final PhantomWings wings;
    /** Voyage de départ pas encore terminé. */
    private final NamespacedKey pending;
    private final RacePassives passives = new RacePassives(this);
    private final RacePowers powers = new RacePowers(this);
    private final RaceMenu menu = new RaceMenu(this);
    private final RaceSkills skills = new RaceSkills(this);
    private RaceAura aura;
    private final Map<UUID, Long> protectedUntil = new HashMap<>();
    /** Race choisie, lieu de départ en cours de recherche. */
    private final Set<UUID> arriving = new HashSet<>();
    private Map<UUID, Race> races = new HashMap<>();
    private Set<UUID> exiles = new HashSet<>();
    private java.util.function.Predicate<Player> before = player -> false;
    private RaceStore store;

    public RaceModule(HardcoreModule hardcore, TeleportModule teleport) {
        this.teleport = teleport;
        this.hardcore = hardcore;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.wings = new PhantomWings(hardcore.plugin());
        this.pending = new NamespacedKey(hardcore.plugin(), "depart_race");
    }

    public void start() throws Exception {
        store = new RaceStore(plugin().getDataFolder().toPath().resolve("races.db"));
        races = store.all();
        exiles = store.exiles();
        skills.start(store);
        teleport.overworldLock(player -> exiles.contains(player.getUniqueId()));
        hardcore.healthBonus(id -> races.containsKey(id) ? races.get(id).healthBonus() : 0);
        hardcore.onDeath(this::forget);
        // Rattrape une coupure survenue juste après une mort.
        for (Soul soul : hardcore.registry().allDead()) forget(soul.id());

        var events = plugin().getServer().getPluginManager();
        hardcore.combat().truce((attacker, victim) -> isProtected(attacker));
        for (Listener listener : new Listener[]{this, wings, passives, powers, new RaceGifts(this), new RaceMasteries(this)}) events.registerEvents(listener, plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::tick, 20, 20);
        aura = new RaceAura(this);
        aura.start();

        RaceCommands commands = new RaceCommands(this, menu, powers);
        for (String name : new String[]{"race", "pouvoir"}) {
            var command = plugin().getCommand(name);
            if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : " + name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
    }

    public void stop() {
        if (store == null) return;
        skills.flush();
        attempts.run(null, store::close);
    }

    /** Étape à passer avant le choix ; retourne true tant qu'elle s'en occupe. */
    public void before(java.util.function.Predicate<Player> step) {
        before = step;
    }

    private void tick() {
        long now = System.currentTimeMillis();
        protectedUntil.entrySet().removeIf(entry -> {
            if (entry.getValue() > now) return false;
            Player player = plugin().getServer().getPlayer(entry.getKey());
            if (player != null) player.sendMessage(messages().get("race-protection-fin"));
            return true;
        });
        for (Player player : plugin().getServer().getOnlinePlayers()) {
            if (player.isDead() || hardcore.registry().dead(player.getUniqueId()).isPresent()) continue;
            if (race(player) == null) {
                // Rouvre le menu s'il a été fermé.
                if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof Menu) && !before.test(player)) menu.choose(player);
            } else if (!arriving.contains(player.getUniqueId())) {
                passives.tick(player);
            }
        }
    }

    // ─── Choix ──────────────────────────────────────────────────────────

    /** Choix du joueur. Sans effet s'il a déjà une race. */
    void pick(Player player, Race race) {
        if (race(player) != null) return;
        attempts.run(player, () -> {
            assign(player, race);
            plugin().getServer().broadcast(messages().get("race-choisie", "joueur", player.getName(), "race", race.label()));
            depart(player, race);
        });
    }

    /** Change la race sans téléporter. null : le joueur devra choisir de nouveau. */
    void assign(Player player, Race race) throws java.sql.SQLException {
        store.set(player.getUniqueId(), race);
        if (race != race(player)) skills.forget(player.getUniqueId());
        if (race == null) races.remove(player.getUniqueId());
        else races.put(player.getUniqueId(), race);
        if (race == Race.PHANTOM) wings.equip(player);
        else wings.remove(player);
        hardcore.applyHealth(player);
        exile(player.getUniqueId(), false);
    }

    private void forget(UUID id) {
        races.remove(id);
        skills.forget(id);
        skills.flush();
        protectedUntil.remove(id);
        exile(id, false);
        attempts.run(null, () -> store.set(id, null));
    }

    /** "BLAZE;xp;pouvoir;corps;volonté", null sans race. */
    public String snapshot(Player player) {
        Race race = race(player);
        return race == null ? null : race.name() + ";" + skills.write(player);
    }

    public void restore(Player player, String saved) throws java.sql.SQLException {
        String[] parts = saved.split(";", 2);
        Race race = Race.parse(parts[0]).orElse(null);
        if (race == null) return;
        assign(player, race);
        skills.read(player, parts[1]);
        hardcore.applyHealth(player);
    }

    /** Lisible pour un joueur déconnecté. */
    public Race race(UUID player) {
        return races.get(player);
    }

    private void depart(Player player, Race race) {
        switch (race) {
            case ZOMBIE -> travel(player, World.Environment.NORMAL, true);
            case BLAZE -> {
                // Nether fermé : il commence dans l'Overworld, sans être pénalisé.
                if (open(World.Environment.NETHER)) travel(player, World.Environment.NETHER, false);
                else protect(player);
            }
            case ENDER -> {
                List<World.Environment> all = new ArrayList<>(List.of(World.Environment.NORMAL));
                if (open(World.Environment.NETHER)) all.add(World.Environment.NETHER);
                // Sans portail de sortie, un joueur seul resterait coincé dans l'End pour toujours.
                if (open(World.Environment.THE_END) && (plugin().getConfig().getBoolean("races.ender-end-avant-dragon")
                        || SpotFinder.dragonKilled(SpotFinder.world(World.Environment.THE_END)))) {
                    all.add(World.Environment.THE_END);
                }
                travel(player, all.get(ThreadLocalRandom.current().nextInt(all.size())), false);
            }
            default -> protect(player);
        }
    }

    private static boolean open(World.Environment type) {
        return SpotFinder.locked(SpotFinder.world(type)) == 0;
    }

    /** Se déconnecter pendant la recherche ne doit pas éviter le départ : il reprend au retour. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String trip = player.getPersistentDataContainer().get(pending, PersistentDataType.STRING);
        if (trip == null) return;
        plugin().getServer().getScheduler().runTaskLater(plugin(), () -> {
            if (!player.isOnline() || race(player) == null || hardcore.registry().dead(player.getUniqueId()).isPresent()) {
                player.getPersistentDataContainer().remove(pending);
                return;
            }
            String[] parts = trip.split(";");
            travel(player, World.Environment.valueOf(parts[0]), Boolean.parseBoolean(parts[1]));
        }, 2);
    }

    private void travel(Player player, World.Environment type, boolean cave) {
        World world = SpotFinder.world(type);
        if (world == null) {
            protect(player);
            return;
        }
        UUID id = player.getUniqueId();
        arriving.add(id);
        player.getPersistentDataContainer().set(pending, PersistentDataType.STRING, type + ";" + cave);
        player.sendMessage(messages().get("race-voyage"));
        Consumer<Location> arrive = spot -> {
            // Parti entre-temps, ou déjà revenu avec une nouvelle recherche.
            if (plugin().getServer().getPlayer(id) != player) return;
            arriving.remove(id);
            player.getPersistentDataContainer().remove(pending);
            if (spot == null || !player.teleport(spot)) player.sendMessage(messages().get("race-voyage-rate"));
            else if (type != World.Environment.NORMAL) exile(id, true);
            player.setFallDistance(0);
            protect(player);
        };
        if (cave) {
            SpotFinder.search(world, 0, 1500, 40, SafeSpot::findCave, arrive);
        } else if (type == World.Environment.THE_END) {
            // Les îles extérieures, celles qu'on atteint après la mort du dragon.
            SpotFinder.search(world, 1000, 3000, 40, SafeSpot::find, arrive);
        } else {
            SpotFinder.search(world, 0, 1500, 40, SafeSpot::find, arrive);
        }
    }

    /** Le temps de s'équiper ou de partir : ni dégâts reçus, ni dégâts donnés. */
    private void protect(Player player) {
        int seconds = Math.max(0, plugin().getConfig().getInt("races.protection-depart"));
        if (seconds == 0) return;
        protectedUntil.put(player.getUniqueId(), System.currentTimeMillis() + seconds * 1000L);
        player.sendMessage(messages().get("race-protection", "secondes", seconds));
    }

    private boolean frozen(Player player) {
        // Un fantôme n'a plus de race, mais il se promène.
        if (hardcore.registry().dead(player.getUniqueId()).isPresent()) return false;
        return race(player) == null || arriving.contains(player.getUniqueId());
    }

    /** Figé en attente de choix, ou fraîchement arrivé. */
    public boolean isProtected(Player player) {
        return frozen(player) || protectedUntil.getOrDefault(player.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    // ─── Protection et immobilité ───────────────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        // Le vide et /kill passent toujours, sinon on tomberait sans fin.
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID
                || event.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        if (event.getEntity() instanceof Player player && isProtected(player)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        // Seulement contre un joueur : on peut toujours se défendre contre un monstre.
        if (event.getEntity() instanceof Player && hardcore.combat().attacker(event) instanceof Player player
                && isProtected(player)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition() || !frozen(event.getPlayer())) return;
        // La chute reste permise : bloqué en l'air, le joueur serait éjecté pour "vol".
        Location to = event.getTo().clone();
        to.setX(event.getFrom().getX());
        to.setZ(event.getFrom().getZ());
        to.setY(Math.min(event.getFrom().getY(), event.getTo().getY()));
        event.setTo(to);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        freeze(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        freeze(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        freeze(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        freeze(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        freeze(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!frozen(event.getPlayer()) || event.getPlayer().hasPermission("smp.admin")
                || StaffModule.working(event.getPlayer(), event.getMessage())) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage(messages().get("race-dabord"));
    }

    private void freeze(Player player, Cancellable event) {
        if (frozen(player)) event.setCancelled(true);
    }

    private void exile(UUID id, boolean exiled) {
        if (exiled ? exiles.add(id) : exiles.remove(id)) attempts.run(null, () -> store.exile(id, exiled));
    }

    /** Arrivé dans l'Overworld par ses propres moyens : le /rtp Overworld se débloque. */
    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (arriving.contains(player.getUniqueId())) return;
        if (player.getWorld().equals(SpotFinder.world(World.Environment.NORMAL))) exile(player.getUniqueId(), false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        arriving.remove(event.getPlayer().getUniqueId());
    }

    // ─── Accès ──────────────────────────────────────────────────────────

    /** null tant que le joueur n'a pas choisi. */
    public Race race(Player player) {
        return races.get(player.getUniqueId());
    }

    RaceAura aura() {
        return aura;
    }

    public RaceSkills skills() {
        return skills;
    }

    /** Bonus permanents venant des compétences. */
    public List<fr.runehollow.smp.util.Perks.Perk> perks(Player player) {
        return skills.perks(player);
    }

    public PhantomWings wings() {
        return wings;
    }

    public JavaPlugin plugin() {
        return hardcore.plugin();
    }

    public Messages messages() {
        return hardcore.messages();
    }

    public Attempts attempts() {
        return attempts;
    }
}
