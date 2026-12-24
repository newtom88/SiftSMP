package fr.runehollow.smp.spirit;

import fr.runehollow.smp.beyond.Shards;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.job.JobListener;
import fr.runehollow.smp.look.Glyph;
import fr.runehollow.smp.look.Looks;
import fr.runehollow.smp.look.PackFont;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Messages;
import fr.runehollow.smp.util.Perks;
import fr.runehollow.smp.world.WorldModule;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Barre d'âme au-dessus de la barre d'objets : remplie par les combats, dépensée en passifs, sorts et seconde chance. */
public final class SpiritModule implements Listener, TabExecutor {

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final RaceModule races;
    private final ClanModule clans;
    private final WorldModule world;
    private final Shards shards;
    private final Attempts attempts;
    private final Perks perks;
    private final NamespacedKey focus;
    private final NamespacedKey hidden;
    private final Set<UUID> dirty = new HashSet<>();
    private final Map<UUID, Map<Spell, Long>> ready = new HashMap<>();
    private final Map<UUID, Long> lastUse = new HashMap<>();
    private final Casting casting;
    /** Fin de l'Éveil de chaque joueur. */
    private final Map<UUID, Long> awake = new HashMap<>();
    /** Ennemis tués à la suite, et heure du dernier. */
    private final Map<UUID, Streak> streaks = new HashMap<>();

    private record Streak(int kills, long last) {
    }
    private Map<UUID, Spirit> spirits = new HashMap<>();
    private SpiritStore store;

    public SpiritModule(HardcoreModule hardcore, EconomyModule economy, RaceModule races, ClanModule clans, WorldModule world, Shards shards, Perks perks) {
        this.clans = clans;
        this.shards = shards;
        this.hardcore = hardcore;
        this.economy = economy;
        this.races = races;
        this.world = world;
        this.perks = perks;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.casting = new Casting(hardcore.plugin(), clans);
        this.focus = new NamespacedKey(hardcore.plugin(), "focus_ame");
        this.hidden = new NamespacedKey(hardcore.plugin(), "barre_ame_cachee");
    }

    public void start() throws Exception {
        store = new SpiritStore(plugin().getDataFolder().toPath().resolve("esprits.db"));
        spirits = store.all();
        hardcore.onDeath(id -> {
            if (!spirits.containsKey(id)) return;
            spirits.get(id).die(plugin().getConfig().getInt("ame.passifs-perdus"));
            dirty.add(id);
            flush();
        });
        perks.source(this::bonuses);
        plugin().getServer().getPluginManager().registerEvents(this, plugin());
        var scheduler = plugin().getServer().getScheduler();
        scheduler.runTaskTimer(plugin(), this::draw, 20, 20);
        scheduler.runTaskTimer(plugin(), this::flush, 200, 200);
        Commands.register(plugin(), this, "esprit");
    }

    public void stop() {
        if (store == null) return;
        flush();
        attempts.run(null, store::close);
    }

    private void flush() {
        if (dirty.isEmpty()) return;
        attempts.run(null, () -> {
            Map<UUID, Spirit> changed = new HashMap<>();
            for (UUID id : dirty) changed.put(id, spirits.get(id));
            store.save(changed);
            dirty.clear();
        });
    }

    private Spirit of(Player player) {
        return spirits.computeIfAbsent(player.getUniqueId(), id -> new Spirit());
    }

    public String snapshot(Player player) {
        Spirit spirit = spirits.get(player.getUniqueId());
        return spirit == null || spirit.souls() == 0 && spirit.passivesText().isEmpty() ? null : spirit.souls() + ";" + spirit.passivesText();
    }

    public void restore(Player player, String saved) {
        // "120;VITALITE:2", ou "120" pour une mort d'avant cette version.
        String[] parts = saved.split(";", 2);
        of(player).restore(Integer.parseInt(parts[0]), parts.length > 1 ? parts[1] : "");
        dirty.add(player.getUniqueId());
        flush();
    }

    private boolean awake(Player player) {
        return awake.getOrDefault(player.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    /** Moins de 10 s entre deux victimes : +10 % d'âmes à chaque fois, jusqu'à +50 %. */
    private int streak(Player player) {
        Streak streak = streaks.get(player.getUniqueId());
        return streak == null || System.currentTimeMillis() - streak.last() > 10_000 ? 0 : streak.kills();
    }

    private boolean active(Player player) {
        return !player.isDead() && races.race(player) != null && hardcore.registry().dead(player.getUniqueId()).isEmpty()
                && player.getGameMode() != GameMode.SPECTATOR;
    }

    // ─── Barre ──────────────────────────────────────────────────────────

    private void draw() {
        for (Player player : plugin().getServer().getOnlinePlayers()) {
            if (active(player) && !player.getPersistentDataContainer().has(hidden, PersistentDataType.BYTE)) {
                ActionBar.background(player, bar(player));
            }
        }
    }

    private Component bar(Player player) {
        Spirit spirit = of(player);
        UUID id = player.getUniqueId();
        Component bar = PackFont.soulBar(id, spirit.souls(), Spirit.MAX)
                .append(Component.text(" " + spirit.souls(), spirit.souls() == Spirit.MAX ? NamedTextColor.GOLD : NamedTextColor.AQUA));
        for (int i = 0; i < 2; i++) {
            Spell spell = spirit.slot(i);
            if (spell == null || !spell.usable(races.race(player))) continue;
            long wait = wait(player, spell);
            NamedTextColor color = wait > 0 || spirit.souls() < spirit.cost(spell, awake(player)) ? NamedTextColor.DARK_GRAY : NamedTextColor.AQUA;
            bar = bar.append(Component.text("  ")).append(PackFont.icon(id, Glyph.ECLAIR, color)).append(Component.text(" " + spell.label() + (wait > 0 ? " " + (wait + 999) / 1000 + "s" : ""), color));
        }
        if (awake(player)) bar = bar.append(Component.text("  Éveil !", NamedTextColor.GOLD));
        int streak = streak(player);
        if (streak >= 2) bar = bar.append(Component.text("  Série x" + streak, NamedTextColor.YELLOW));
        return spirit.chance() == Spirit.Chance.PRETE ? bar.append(Component.text("  ")).append(PackFont.icon(id, Glyph.CHANCE, NamedTextColor.GREEN)) : bar;
    }

    // ─── Gagner ─────────────────────────────────────────────────────────

    /** Rien pour les monstres de spawner : une ferme remplirait la barre toute seule. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim) || !active(killer)) return;
        int souls;
        if (victim instanceof Player) {
            souls = plugin().getConfig().getInt("ame.joueur");
        } else {
            if (!(victim instanceof Enemy) || JobListener.farmed(victim)) return;
            var health = victim.getAttribute(Attribute.MAX_HEALTH);
            double life = health == null ? 20 : health.getBaseValue();
            souls = life >= 150 ? plugin().getConfig().getInt("ame.boss") : (int) Math.clamp(Math.round(life / 5), 1, 15);
        }
        int streak = streak(killer);
        streaks.put(killer.getUniqueId(), new Streak(streak + 1, System.currentTimeMillis()));
        int bonus = 10 * Math.min(5, streak);
        reward(killer, Math.round((world.bloodMoon() ? souls * 2 : souls) * (100 + bonus) / 100f));
        int siphon = Passive.SIPHON.value(of(killer).level(Passive.SIPHON));
        if (siphon > 0) killer.heal(siphon);
        killer.getWorld().spawnParticle(Particle.SOUL, victim.getLocation().add(0, 1, 0), 6, 0.3, 0.4, 0.3, 0.02);
    }

    public void reward(Player player, int souls) {
        of(player).gain(souls);
        dirty.add(player.getUniqueId());
    }

    private List<Perks.Perk> bonuses(Player player) {
        Spirit spirit = spirits.get(player.getUniqueId());
        if (spirit == null || !active(player)) return List.of();
        return List.of(new Perks.Perk("ame_vitalite", Attribute.MAX_HEALTH, 2 * spirit.level(Passive.VITALITE), false),
                new Perks.Perk("ame_plume", Attribute.SAFE_FALL_DISTANCE, spirit.level(Passive.PLUME), false),
                new Perks.Perk("ame_celerite", Attribute.MOVEMENT_SPEED, 0.02 * spirit.level(Passive.CELERITE), true),
                new Perks.Perk("ame_fureur", Attribute.ATTACK_DAMAGE, 0.02 * spirit.level(Passive.FUREUR), true),
                new Perks.Perk("ame_tenacite", Attribute.ARMOR, spirit.level(Passive.TENACITE), false));
    }

    // ─── Seconde chance ─────────────────────────────────────────────────

    /** Après la protection des débutants, avant tout ce qui suit une vraie mort. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        Spirit spirit = spirits.get(player.getUniqueId());
        if (spirit == null || !spirit.useChance()) return;
        dirty.add(player.getUniqueId());
        flush();
        event.setCancelled(true);
        event.setReviveHealth(8);
        plugin().getServer().getScheduler().runTask(plugin(), () -> {
            if (!player.isOnline()) return;
            player.setFireTicks(0);
            player.setFallDistance(0);
            player.setNoDamageTicks(60);
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 100, 4));
            player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 300, 0));
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1));
            // Dans le vide, revivre sur place ne servirait à rien.
            if (player.getY() < player.getWorld().getMinHeight()) {
                player.teleport(plugin().getServer().getWorlds().getFirst().getSpawnLocation());
            }
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 1, 0.7f);
            player.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, player.getLocation().add(0, 1, 0), 60, 0.5, 1, 0.5, 0.05);
            plugin().getServer().broadcast(messages().get("ame-chance-utilisee", "joueur", player.getName()));
        });
    }

    // ─── Focus et sorts ─────────────────────────────────────────────────

    private ItemStack createFocus() {
        ItemStack item = Menu.item(Material.AMETHYST_SHARD, "Focus d'âme", "Clic droit : premier sort",
                "Accroupi + clic droit : second sort", "/esprit pour choisir tes sorts");
        ItemMeta meta = item.getItemMeta();
        meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(focus, PersistentDataType.BYTE, (byte) 1);
        Looks.apply(meta, "focus_ame");
        item.setItemMeta(meta);
        return item;
    }

    private boolean isFocus(ItemStack item) {
        return item != null && item.getType() == Material.AMETHYST_SHARD && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(focus, PersistentDataType.BYTE);
    }

    /** Donné gratuitement : il ne doit pas remplacer un vrai éclat dans une recette. */
    @EventHandler
    public void onCraft(PrepareItemCraftEvent event) {
        for (ItemStack item : event.getInventory().getMatrix()) if (isFocus(item)) event.getInventory().setResult(null);
    }

    // Pas de ignoreCancelled : un clic dans le vide arrive toujours "annulé".
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!event.getAction().isRightClick() || !isFocus(event.getItem()) || !active(player)) return;
        event.setCancelled(true);
        long now = System.currentTimeMillis();
        // Un seul clic peut envoyer deux événements (bloc puis vide).
        if (now - lastUse.getOrDefault(player.getUniqueId(), 0L) < 300) return;
        lastUse.put(player.getUniqueId(), now);
        Spell spell = of(player).slot(player.isSneaking() ? 1 : 0);
        if (spell == null) plugin().getServer().getScheduler().runTask(plugin(), () -> open(player));
        else cast(player, spell);
    }

    private long wait(Player player, Spell spell) {
        return ready.getOrDefault(player.getUniqueId(), Map.of()).getOrDefault(spell, 0L) - System.currentTimeMillis();
    }

    private void cast(Player player, Spell spell) {
        if (races.isProtected(player)) return;
        if (!spell.usable(races.race(player))) {
            ActionBar.show(player, messages().get("ame-autre-race", "race", spell.race().label()));
            return;
        }
        long wait = wait(player, spell);
        if (wait > 0) {
            ActionBar.show(player, messages().get("race-recharge", "secondes", (wait + 999) / 1000));
            return;
        }
        Spirit spirit = of(player);
        int cost = spirit.cost(spell, awake(player));
        if (spirit.souls() < cost) {
            ActionBar.show(player, messages().get("ame-insuffisante", "nombre", cost));
            return;
        }
        // Rien n'est dépensé si le sort n'a pas de cible.
        if (!casting.cast(player, spell, spirit.level(spell))) {
            ActionBar.show(player, messages().get("ame-sans-cible"));
            return;
        }
        spirit.spend(cost);
        if (spell == Spell.EVEIL) awake.put(player.getUniqueId(), System.currentTimeMillis() + Spell.awakening(spirit.level(spell)) * 1000L);
        dirty.add(player.getUniqueId());
        ready.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>())
                .put(spell, System.currentTimeMillis() + Math.round(spirit.cooldown(spell) * 1000));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL || !(event.getEntity() instanceof Player player)) return;
        if (casting.landed(player)) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        lastUse.remove(id);
        awake.remove(id);
        streaks.remove(id);
        casting.forget(id);
        ActionBar.forget(id);
    }

    // ─── Menu ───────────────────────────────────────────────────────────

    private static Material material(String name) {
        Material found = Material.matchMaterial(name);
        return found == null ? Material.PAPER : found;
    }

    private void open(Player player) {
        if (!active(player)) return;
        Spirit spirit = of(player);
        Menu menu = new Menu(54, "Barre d'âme");
        menu.set(4, Menu.icon(Material.SOUL_LANTERN, "Âmes : " + spirit.souls() + " / " + Spirit.MAX,
                Menu.bar(spirit.souls(), Spirit.MAX), "Tue des monstres et des joueurs", "Double sous la Lune de sang", "Enchaîne les victimes : jusqu'à +50 %",
                "À ta mort, la réserve est perdue et", "chaque passif perd un niveau. Les sorts restent"));
        int slot = 10;
        for (Passive passive : Passive.values()) {
            int level = spirit.level(passive);
            List<String> lore = new ArrayList<>(List.of(Menu.bar(level, Passive.MAX)));
            if (level > 0) lore.add("Actuel : " + passive.describe(level));
            if (level < Passive.MAX) {
                lore.add("Suivant : " + passive.describe(level + 1));
                lore.add("Prix : " + Passive.price(level) + " âmes");
                lore.add("Clique pour améliorer");
            } else lore.add("Niveau maximum !");
            // Sept par ligne, puis le reste centré dessous.
            if (slot == 17) slot = 21;
            menu.set(slot++, Menu.icon(material(passive.icon()), passive.label() + " " + "I".repeat(level), lore.toArray(String[]::new)),
                    level == Passive.MAX ? null : p -> buy(p, of(p).level(passive) == level && of(p).raise(passive)));
        }
        slot = 28;
        for (Spell spell : Spell.values()) {
            // Sept sorts pour tous, puis celui de la race actuelle sur la ligne du bas.
            if (!spell.usable(races.race(player))) continue;
            int level = spirit.level(spell);
            List<String> lore = new ArrayList<>(List.of(spell.text(level), "Coût : " + spirit.cost(spell, awake(player)) + " âmes",
                    "Recharge : " + Math.round(spirit.cooldown(spell)) + " s"));
            if (spell.race() != null) lore.add("Réservé à la race " + spell.race().label());
            lore.add(level == 0 ? "Prix : " + spell.price(0) + " âmes" : place(spirit, spell));
            lore.add(level == 0 ? "Clique pour l'apprendre" : "Clique pour l'équiper ou l'améliorer");
            menu.set(spell.race() != null ? 37 : slot++, Menu.icon(material(spell.icon()), spell.label() + (level == 0 ? "" : " " + "I".repeat(level)), lore.toArray(String[]::new)),
                    level > 0 ? p -> spellMenu(p, spell) : p -> buy(p, of(p).learn(spell)));
        }
        int price = Math.clamp(plugin().getConfig().getInt("ame.seconde-chance"), 1, Spirit.MAX);
        menu.set(39, switch (spirit.chance()) {
            case AUCUNE -> Menu.icon(Material.TOTEM_OF_UNDYING, "Seconde chance", "Évite ta prochaine mort définitive", "Une seule fois par vie",
                    "Prix : " + price + " âmes", "Clique pour la préparer");
            case PRETE -> Menu.icon(Material.LIME_DYE, "Seconde chance", "Prête : ta prochaine mort sera évitée !");
            case UTILISEE -> Menu.icon(Material.GRAY_DYE, "Seconde chance", "Déjà utilisée dans cette vie");
        }, p -> {
            if (of(p).chance() == Spirit.Chance.AUCUNE) buy(p, of(p).prepareChance(price));
        });
        menu.set(41, Menu.icon(Material.AMETHYST_SHARD, "Prendre un Focus d'âme", "L'objet qui lance tes sorts", "Clique pour le recevoir, c'est gratuit"),
                this::giveFocus);
        boolean off = player.getPersistentDataContainer().has(hidden, PersistentDataType.BYTE);
        menu.set(43, Menu.icon(Material.PAINTING, off ? "Afficher la barre" : "Cacher la barre"), p -> {
            if (off) p.getPersistentDataContainer().remove(hidden);
            else p.getPersistentDataContainer().set(hidden, PersistentDataType.BYTE, (byte) 1);
            open(p);
        });
        menu.open(player);
    }

    private void buy(Player player, boolean done) {
        if (done) {
            dirty.add(player.getUniqueId());
            flush();
            perks.refresh(player);
            player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 0.8f);
        } else {
            player.sendMessage(messages().get("ame-manque"));
        }
        open(player);
    }

    private static String place(Spirit spirit, Spell spell) {
        return spirit.slot(0) == spell ? "Équipé : clic droit" : spirit.slot(1) == spell ? "Équipé : accroupi + clic droit" : "Non équipé";
    }

    private void spellMenu(Player player, Spell spell) {
        Spirit spirit = of(player);
        int level = spirit.level(spell);
        Menu menu = new Menu(27, spell.label() + " " + "I".repeat(level));
        for (int i = 0; i < 2; i++) {
            int index = i;
            Spell current = spirit.slot(i);
            menu.set(10 + 2 * i, Menu.icon(Material.AMETHYST_SHARD, i == 0 ? "Clic droit" : "Accroupi + clic droit",
                    "Actuel : " + (current == null ? "aucun" : current.label()), "Clique pour y mettre ce sort"), p -> {
                of(p).equip(spell, index);
                dirty.add(p.getUniqueId());
                open(p);
            });
        }
        if (level == Spell.MAX) menu.set(15, Menu.icon(Material.NETHER_STAR, "Niveau maximum", spell.text(level)));
        else {
            List<String> lore = new ArrayList<>(List.of("Maintenant : " + spell.text(level), "Ensuite : " + spell.text(level + 1),
                    "Prix : " + spell.price(level) + " âmes"));
            if (spell.shards(level) > 0) {
                lore.add("et " + spell.shards(level) + " Éclats du Vide (tu en as " + shards.of(player.getUniqueId()) + ")");
                lore.add("Les Éclats se gagnent après le dragon : /vide");
            }
            lore.add("Clique pour améliorer");
            menu.set(15, Menu.icon(Material.ENCHANTED_BOOK, "Passer au niveau " + "I".repeat(level + 1), lore.toArray(String[]::new)),
                    p -> improve(p, spell, level));
        }
        menu.set(22, Menu.icon(Material.ARROW, "Retour"), this::open);
        menu.open(player);
    }

    private void improve(Player player, Spell spell, int shown) {
        Spirit spirit = of(player);
        if (spirit.level(spell) != shown) return;
        // Les âmes d'abord vérifiées : des Éclats ne doivent pas partir pour rien.
        if (spirit.souls() < spell.price(shown)) {
            buy(player, false);
            return;
        }
        if (!shards.spend(player.getUniqueId(), spell.shards(shown))) {
            player.sendMessage(messages().get("vide-manque"));
            return;
        }
        buy(player, spirit.improve(spell));
    }

    private void giveFocus(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isFocus(item)) {
                player.sendMessage(messages().get("ame-focus-deja"));
                return;
            }
        }
        if (player.getInventory().firstEmpty() == -1) player.sendMessage(messages().get("inventaire-plein"));
        else economy.give(player, createFocus());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 3 && args[0].equalsIgnoreCase("donner") && sender.hasPermission("smp.admin")) {
            Player target = plugin().getServer().getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(messages().get("joueur-introuvable"));
                return true;
            }
            try {
                of(target).gain(Integer.parseInt(args[2]));
            } catch (NumberFormatException e) {
                return false;
            }
            dirty.add(target.getUniqueId());
            sender.sendMessage(messages().get("ame-donnee", "joueur", target.getName(), "nombre", of(target).souls()));
            return true;
        }
        if (!(sender instanceof Player player)) return false;
        open(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("smp.admin")) return List.of();
        if (args.length == 1) return List.of("donner");
        return args.length == 2 ? plugin().getServer().getOnlinePlayers().stream().map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList() : List.of();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }

    private Messages messages() {
        return hardcore.messages();
    }
}
