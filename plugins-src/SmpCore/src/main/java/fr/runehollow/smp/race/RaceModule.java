package fr.runehollow.smp.race;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.hardcore.Soul;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.teleport.SpotFinder;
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
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.HashSet;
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
    private final Attempts attempts;
    private final PhantomWings wings;
    private final RacePassives passives = new RacePassives(this);
    private final RacePowers powers = new RacePowers(this);
    private final RaceMenu menu = new RaceMenu(this);
    private final Map<UUID, Long> protectedUntil = new HashMap<>();
    /** Race choisie, lieu de départ en cours de recherche. */
    private final Set<UUID> arriving = new HashSet<>();
    private Map<UUID, Race> races = new HashMap<>();
    private RaceStore store;

    public RaceModule(HardcoreModule hardcore) {
        this.hardcore = hardcore;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.wings = new PhantomWings(hardcore.plugin());
    }

    public void start() throws Exception {
        store = new RaceStore(plugin().getDataFolder().toPath().resolve("races.db"));
        races = store.all();
        hardcore.healthBonus(id -> races.containsKey(id) ? races.get(id).healthBonus() : 0);
        hardcore.onDeath(this::forget);
        // Rattrape une coupure survenue juste après une mort.
        for (Soul soul : hardcore.registry().allDead()) forget(soul.id());

        var events = plugin().getServer().getPluginManager();
        for (Listener listener : new Listener[]{this, wings, passives, powers}) events.registerEvents(listener, plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::tick, 20, 20);

        RaceCommands commands = new RaceCommands(this, menu, powers);
        for (String name : new String[]{"race", "pouvoir"}) {
            var command = plugin().getCommand(name);
            if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : " + name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
    }

    public void stop() {
        if (store != null) attempts.run(null, store::close);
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
                if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof Menu)) menu.choose(player);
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
        if (race == null) races.remove(player.getUniqueId());
        else races.put(player.getUniqueId(), race);
        if (race == Race.PHANTOM) wings.equip(player);
        else wings.remove(player);
        hardcore.applyHealth(player);
    }

    private void forget(UUID id) {
        races.remove(id);
        protectedUntil.remove(id);
        attempts.run(null, () -> store.set(id, null));
    }

    private void depart(Player player, Race race) {
        switch (race) {
            case ZOMBIE -> travel(player, World.Environment.NORMAL, true);
            case BLAZE -> travel(player, World.Environment.NETHER, false);
            case ENDER -> {
                World.Environment[] all = {World.Environment.NORMAL, World.Environment.NETHER, World.Environment.THE_END};
                travel(player, all[ThreadLocalRandom.current().nextInt(all.length)], false);
            }
            default -> protect(player);
        }
    }

    private void travel(Player player, World.Environment type, boolean cave) {
        World world = SpotFinder.world(type);
        if (world == null) {
            protect(player);
            return;
        }
        UUID id = player.getUniqueId();
        arriving.add(id);
        player.sendMessage(messages().get("race-voyage"));
        Consumer<Location> arrive = spot -> {
            arriving.remove(id);
            if (!player.isOnline()) return;
            if (spot == null || !player.teleport(spot)) player.sendMessage(messages().get("race-voyage-rate"));
            player.setFallDistance(0);
            protect(player);
        };
        if (cave) {
            SpotFinder.search(world, 0, 1500, 40, SafeSpot::findCave, arrive);
        } else if (type == World.Environment.THE_END) {
            // Île centrale, entre les piliers et le bord : les cités restent derrière le dragon.
            SpotFinder.search(world, 55, 85, 40, SafeSpot::find, arrive);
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
        if (event.getEntity() instanceof Player && hardcore.combat().attacker(event.getDamager()) instanceof Player player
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
        if (!frozen(event.getPlayer()) || event.getPlayer().hasPermission("smp.admin")) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage(messages().get("race-dabord"));
    }

    private void freeze(Player player, Cancellable event) {
        if (frozen(player)) event.setCancelled(true);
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
