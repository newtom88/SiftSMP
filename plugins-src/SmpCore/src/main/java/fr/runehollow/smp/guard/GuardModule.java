package fr.runehollow.smp.guard;

import io.papermc.paper.event.entity.EntityKnockbackEvent;
import fr.runehollow.smp.guard.Watch.Check;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.look.PackFont;
import fr.runehollow.smp.staff.StaffModule;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Messages;
import io.papermc.paper.event.packet.ClientTickEndEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerRiptideEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.event.vehicle.VehicleExitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Anti-triche prudent : il ramène en arrière et prévient le staff, il ne sanctionne jamais tout seul.
 * Sur un serveur à mort définitive, une fausse accusation coûterait trop cher.
 */
public final class GuardModule implements Listener, TabExecutor {

    private final HardcoreModule hardcore;
    private final StaffModule staff;
    private final Map<UUID, Watch> watches = new HashMap<>();
    private final Map<UUID, Long> alerted = new HashMap<>();
    private final Map<UUID, Location> safe = new HashMap<>();
    private long lastTick;
    private long lagUntil;

    public GuardModule(HardcoreModule hardcore, StaffModule staff) {
        this.hardcore = hardcore;
        this.staff = staff;
    }

    public void start() {
        plugin().getServer().getPluginManager().registerEvents(this, plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), () -> {
            long now = System.currentTimeMillis();
            // Après un à-coup, les déplacements en retard arrivent tous d'un bloc.
            if (lastTick > 0 && now - lastTick > 250) lagUntil = now + 3000;
            lastTick = now;
        }, 1, 1);
        plugin().getServer().getScheduler().runTaskTimer(plugin(), () -> watches.values().forEach(Watch::cool), 20, 20);
        Commands.register(plugin(), this, "anticheat");
    }

    private Watch of(Player player) {
        return watches.computeIfAbsent(player.getUniqueId(), id -> new Watch());
    }

    private boolean active() {
        return plugin().getConfig().getBoolean("anti-triche.actif");
    }

    private boolean ignored(Player player, long now) {
        return !active() || now < lagUntil || player.getGameMode() != GameMode.SURVIVAL || player.getAllowFlight() || player.isDead()
                || Hidden.onDuty(player) || player.getPing() > 600 || of(player).exempted(now);
    }

    // ─── Déplacements ───────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event instanceof PlayerTeleportEvent || !event.hasChangedPosition()) return;
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        if (ignored(player, now)) return;
        // Des ailes, un trident, un bateau ou une potion ont leurs propres vitesses.
        if (player.isGliding() || player.isRiptiding() || player.isInsideVehicle() || player.hasPotionEffect(PotionEffectType.LEVITATION)
                || player.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE)) {
            of(player).exempt(now + 2000);
            return;
        }
        Watch watch = of(player);
        double dx = event.getTo().getX() - event.getFrom().getX();
        double dz = event.getTo().getZ() - event.getFrom().getZ();
        double dy = event.getTo().getY() - event.getFrom().getY();
        boolean supported = supported(event.getTo());
        if (supported && watch.total() == 0) safe.put(player.getUniqueId(), event.getFrom().clone());

        double speed = watch.move(Math.hypot(dx, dz), now);
        if (speed > limit(player, event.getTo())) flag(player, watch, Check.VITESSE, 1, event);
        if (!player.hasPotionEffect(PotionEffectType.SLOW_FALLING) && watch.air(supported, dy, now) > 1500) flag(player, watch, Check.VOL, 1, event);
    }

    /** Blocs par seconde tolérés : sauts en sprint, plus une marge d'une moitié. */
    private static double limit(Player player, Location at) {
        var speed = player.getAttribute(Attribute.MOVEMENT_SPEED);
        // Le sprint n'est pas toujours connu au même instant que le mouvement.
        double value = speed == null ? 0.13 : Math.max(speed.getValue(), speed.getValue() / (player.isSprinting() ? 1 : 0.77));
        double limit = 56 * value * 1.5 + 1.5;
        Block under = at.getBlock().getRelative(0, -1, 0);
        // Sur la glace, en sautant sous un plafond, on va deux fois plus vite sans tricher.
        if (under.getType().name().contains("ICE") || under.getRelative(0, -1, 0).getType().name().contains("ICE")) limit *= 2;
        return player.isInWater() ? Math.max(limit, 14) : limit;
    }

    /** Quelque chose le porte : un bloc proche, de l'eau, une échelle, une toile, une entité. */
    private static boolean supported(Location at) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                for (int y = -2; y <= 2; y++) {
                    Block block = at.getBlock().getRelative(x, y, z);
                    if (!block.isEmpty()) return true;
                }
            }
        }
        return !at.getWorld().getNearbyEntities(at, 1.2, 1.5, 1.2, e -> !(e instanceof Player)).isEmpty();
    }

    // ─── Combat et rythme ───────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        if (ignored(player, now) || !(event.getAttacked() instanceof LivingEntity target)) return;
        Watch watch = of(player);
        if (watch.attack(now) > 2 * plugin().getConfig().getInt("anti-triche.clics-par-seconde")) flag(player, watch, Check.CADENCE, 0.5, null);
        // Sur téléphone, on frappe en touchant l'écran, pas en visant : aucune conclusion possible.
        if (PackFont.bedrock(player.getUniqueId())) return;
        Vector way = target.getBoundingBox().getCenter().subtract(player.getEyeLocation().toVector());
        double distance = way.length();
        if (distance > 2 && way.normalize().dot(player.getLocation().getDirection()) < -0.2) {
            event.setCancelled(blocking());
            flag(player, watch, Check.VISEE, 2, null);
        }
    }

    @EventHandler
    public void onClientTick(ClientTickEndEvent event) {
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        if (PackFont.bedrock(player.getUniqueId()) || ignored(player, now)) return;
        double rate = of(player).tick(now);
        if (rate > 21.5) flag(player, of(player), Check.TEMPS, 3, null);
    }

    // ─── Ce qui explique un mouvement inhabituel ────────────────────────

    private void excuse(Player player, long millis) {
        of(player).exempt(System.currentTimeMillis() + millis);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        excuse(event.getPlayer(), 2500);
    }

    /** Charge de vent, masse : la poussée passe par l'explosion, sans PlayerVelocityEvent. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent event) {
        if (event.getEntity() instanceof Player player) excuse(player, 2500);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        excuse(event.getPlayer(), 2000);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && (event instanceof EntityDamageByEntityEvent
                || event.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION)) excuse(player, 1500);
    }

    @EventHandler
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.getEntity() instanceof Player player) excuse(player, 3000);
    }

    @EventHandler
    public void onRiptide(PlayerRiptideEvent event) {
        excuse(event.getPlayer(), 4000);
    }

    @EventHandler
    public void onDismount(VehicleExitEvent event) {
        if (event.getExited() instanceof Player player) excuse(player, 2000);
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent event) {
        excuse(event.getPlayer(), 5000);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        excuse(event.getPlayer(), 5000);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        excuse(event.getPlayer(), 8000);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        watches.remove(event.getPlayer().getUniqueId());
        safe.remove(event.getPlayer().getUniqueId());
    }

    // ─── Réagir ─────────────────────────────────────────────────────────

    private boolean blocking() {
        return plugin().getConfig().getBoolean("anti-triche.bloquer");
    }

    private void flag(Player player, Watch watch, Check check, double amount, PlayerMoveEvent move) {
        // Un joueur Bedrock passe par Geyser, dont les mouvements sont moins réguliers.
        double points = watch.suspect(check, PackFont.bedrock(player.getUniqueId()) ? amount / 2 : amount);
        double limit = Math.max(2, plugin().getConfig().getDouble("anti-triche.seuil"));
        if (points < limit) return;
        if (move != null && blocking()) {
            Location back = safe.get(player.getUniqueId());
            // Jamais au-dessus du vide ni dans un autre monde : ramener ne doit pas tuer.
            if (back != null && back.getWorld().equals(player.getWorld()) && back.distanceSquared(player.getLocation()) < 60 * 60) move.setTo(back);
            player.setFallDistance(0);
            watch.exempt(System.currentTimeMillis() + 500);
        }
        watch.forgive(check);
        watch.suspect(check, limit / 2);
        long now = System.currentTimeMillis();
        if (now - alerted.getOrDefault(player.getUniqueId(), 0L) < 60_000) return;
        alerted.put(player.getUniqueId(), now);
        staff.alert("smp.staff", messages().get("staff-triche", "joueur", player.getName(), "controle", check.label,
                "ping", player.getPing(), "jeu", PackFont.bedrock(player.getUniqueId()) ? "Bedrock" : "Java"));
    }

    // ─── /anticheat ─────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        List<Player> suspects = new ArrayList<>(plugin().getServer().getOnlinePlayers());
        suspects.removeIf(p -> of(p).total() < 1);
        suspects.sort(Comparator.comparingDouble((Player p) -> of(p).total()).reversed());
        if (!(sender instanceof Player viewer)) {
            sender.sendMessage(Component.text("Anti-triche " + (active() ? "actif" : "coupé") + ", " + suspects.size() + " joueur(s) à surveiller"));
            return true;
        }
        Menu menu = new Menu(54, "Anti-triche");
        int slot = 0;
        for (Player player : suspects) {
            if (slot >= 45) break;
            List<String> lore = new ArrayList<>();
            of(player).points().forEach((check, points) -> lore.add(check.label + " : " + String.format(Locale.FRANCE, "%.1f", points)));
            lore.add("Ping : " + player.getPing() + " ms");
            lore.add("Clique pour voir son casier");
            ItemStack head = Menu.icon(Material.PLAYER_HEAD, player.getName(), lore.toArray(String[]::new));
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(player);
            head.setItemMeta(meta);
            menu.set(slot++, head, p -> {
                p.closeInventory();
                p.performCommand("casier " + player.getName());
            });
        }
        if (slot == 0) menu.set(22, Menu.icon(Material.LIME_DYE, "Rien à signaler"));
        menu.open(viewer);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return List.of();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }

    private Messages messages() {
        return hardcore.messages();
    }
}
