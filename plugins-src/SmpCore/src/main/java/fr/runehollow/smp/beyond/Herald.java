package fr.runehollow.smp.beyond;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Hidden;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.entity.WitherSkull;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/** Le Héraut du Vide : un boss sur l'île du dragon, trois phases, butin partagé selon les dégâts. */
final class Herald implements Listener {

    /** Au-delà, un joueur ne participe pas au combat et ne voit pas la barre. */
    private static final double ARENA = 120;

    private final HardcoreModule hardcore;
    private final NamespacedKey shade;
    private final BossBar bar = BossBar.bossBar(Component.text("Héraut du Vide", NamedTextColor.DARK_PURPLE), 1,
            BossBar.Color.PURPLE, BossBar.Overlay.NOTCHED_10);
    private final Map<UUID, Double> damage = new HashMap<>();
    /** Part des dégâts de chaque participant, du plus fort au plus faible. */
    private final Consumer<Map<UUID, Double>> victory;
    private WitherSkeleton boss;
    private Location home;
    private long leavesAt;
    private int phase;
    private int seconds;
    private boolean arriving;

    Herald(HardcoreModule hardcore, Consumer<Map<UUID, Double>> victory) {
        this.hardcore = hardcore;
        this.victory = victory;
        this.shade = new NamespacedKey(hardcore.plugin(), "ombre_heraut");
    }

    boolean present() {
        return boss != null || arriving;
    }

    private double config(String key) {
        return hardcore.plugin().getConfig().getDouble("vide.boss." + key);
    }

    /** L'île du dragon, un peu à l'écart du portail. */
    void appear(World end) {
        if (present()) return;
        arriving = true;
        end.getChunkAtAsync(1, 1, true).whenComplete((chunk, error) ->
                hardcore.plugin().getServer().getScheduler().runTask(hardcore.plugin(), () -> {
                    arriving = false;
                    if (error == null) land(end, chunk);
                }));
    }

    private void land(World end, Chunk chunk) {
        home = new Location(end, 24.5, Math.max(60, end.getHighestBlockYAt(24, 24) + 1), 24.5);
        chunk.addPluginChunkTicket(hardcore.plugin());
        damage.clear();
        phase = 1;
        seconds = 0;
        leavesAt = System.currentTimeMillis() + Math.max(5, (long) config("duree")) * 60_000;
        double life = Math.clamp(config("vie") + config("vie-par-joueur") * Math.max(0, fighters().size() - 1), 100, 1024);
        boss = end.spawn(home, WitherSkeleton.class, b -> {
            b.setPersistent(false);
            b.setRemoveWhenFarAway(false);
            b.customName(Component.text("Héraut du Vide", NamedTextColor.DARK_PURPLE));
            b.setCustomNameVisible(true);
            base(b, Attribute.MAX_HEALTH, life);
            base(b, Attribute.SCALE, 2.4);
            base(b, Attribute.ATTACK_DAMAGE, config("degats"));
            base(b, Attribute.ARMOR, 10);
            base(b, Attribute.KNOCKBACK_RESISTANCE, 1);
            base(b, Attribute.FOLLOW_RANGE, 64);
            base(b, Attribute.MOVEMENT_SPEED, 0.3);
            base(b, Attribute.STEP_HEIGHT, 1.5);
            b.setHealth(life);
            var worn = b.getEquipment();
            worn.clear();
            worn.setItemInMainHand(new ItemStack(Material.NETHERITE_HOE));
            worn.setHelmet(new ItemStack(Material.NETHERITE_HELMET));
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HAND, EquipmentSlot.HEAD}) worn.setDropChance(slot, 0);
        });
        end.strikeLightningEffect(home);
        end.playSound(home, Sound.ENTITY_WITHER_SPAWN, 8, 0.6f);
        hardcore.plugin().getServer().broadcast(hardcore.messages().get("heraut-arrive"));
    }

    private static void base(LivingEntity entity, Attribute attribute, double value) {
        var instance = entity.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    private List<Player> fighters() {
        return home.getWorld().getPlayers().stream().filter(p -> !p.isDead() && p.getGameMode() == GameMode.SURVIVAL && !Hidden.is(p)
                && hardcore.registry().dead(p.getUniqueId()).isEmpty() && p.getLocation().distanceSquared(home) < ARENA * ARENA).toList();
    }

    // ─── Combat ─────────────────────────────────────────────────────────

    /** Appelé chaque seconde. Retourne false quand le Héraut vient de repartir sans avoir été vaincu. */
    boolean tick() {
        if (boss == null) return true;
        if (!boss.isValid() || System.currentTimeMillis() > leavesAt) {
            hardcore.plugin().getServer().broadcast(hardcore.messages().get("heraut-parti"));
            clear();
            return false;
        }
        List<Player> fighters = fighters();
        for (Player player : hardcore.plugin().getServer().getOnlinePlayers()) {
            if (fighters.contains(player)) player.showBossBar(bar);
            else player.hideBossBar(bar);
        }
        double part = part();
        bar.progress((float) Math.clamp(part, 0, 1));
        // Ni chute dans le vide, ni fuite : son île est son arène.
        if (boss.getY() < home.getWorld().getMinHeight() + 30 || boss.getLocation().distanceSquared(home) > 70 * 70) blink(home);
        if (fighters.isEmpty()) return true;
        int now = part < 0.33 ? 3 : part < 0.66 ? 2 : 1;
        if (now > phase) {
            phase = now;
            rise(fighters);
        }
        seconds++;
        int rhythm = switch (phase) {
            case 1 -> 8;
            case 2 -> 6;
            default -> 4;
        };
        if (seconds % rhythm != 0) return true;
        Player target = fighters.get(ThreadLocalRandom.current().nextInt(fighters.size()));
        switch (ThreadLocalRandom.current().nextInt(3)) {
            case 0 -> hunt(target);
            case 1 -> slam();
            default -> volley(fighters);
        }
        return true;
    }

    private double part() {
        var life = boss.getAttribute(Attribute.MAX_HEALTH);
        return life == null ? 1 : boss.getHealth() / life.getValue();
    }

    private void blink(Location to) {
        Location from = boss.getLocation();
        boss.setFallDistance(0);
        boss.teleport(to);
        for (Location at : new Location[]{from, to}) {
            at.getWorld().spawnParticle(Particle.REVERSE_PORTAL, at.clone().add(0, 2, 0), 80, 0.8, 1.6, 0.8, 0.05);
            at.getWorld().playSound(at, Sound.ENTITY_ENDERMAN_TELEPORT, 2, 0.5f);
        }
    }

    /** Il surgit derrière sa proie : se percher ne protège pas. */
    private void hunt(Player target) {
        Vector back = target.getLocation().getDirection().setY(0);
        if (back.lengthSquared() < 0.01) back = new Vector(1, 0, 0);
        Location behind = target.getLocation().subtract(back.normalize().multiply(2.5));
        blink(behind.getBlock().isPassable() && !behind.clone().subtract(0, 1, 0).getBlock().isPassable() ? behind : target.getLocation());
        boss.setTarget(target);
    }

    /** Annoncé une seconde et demie avant : on peut s'écarter. */
    private void slam() {
        Location at = boss.getLocation();
        at.getWorld().playSound(at, Sound.ENTITY_WARDEN_SONIC_CHARGE, 2, 0.8f);
        for (int i = 0; i < 48; i++) {
            double angle = Math.PI * 2 * i / 48;
            at.getWorld().spawnParticle(Particle.DRAGON_BREATH, at.clone().add(7 * Math.cos(angle), 0.3, 7 * Math.sin(angle)), 2, 0, 0, 0, 0, 1f);
        }
        WitherSkeleton self = boss;
        hardcore.plugin().getServer().getScheduler().runTaskLater(hardcore.plugin(), () -> {
            if (!self.isValid()) return;
            at.getWorld().spawnParticle(Particle.EXPLOSION, at.clone().add(0, 1, 0), 12, 3, 0.5, 3);
            at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 2, 0.7f);
            for (Player player : fighters()) {
                if (player.getLocation().distanceSquared(at) > 49) continue;
                player.damage(config("onde"), self);
                Vector away = player.getLocation().toVector().subtract(at.toVector()).setY(0);
                // Vers le haut plutôt que vers le bord : le vide n'est pas loin.
                player.setVelocity((away.lengthSquared() < 0.01 ? new Vector() : away.normalize().multiply(0.5)).setY(0.7));
            }
        }, 30);
    }

    private void volley(List<Player> fighters) {
        for (Player target : fighters) {
            Vector way = target.getEyeLocation().toVector().subtract(boss.getEyeLocation().toVector());
            if (way.lengthSquared() < 1) continue;
            WitherSkull skull = boss.launchProjectile(WitherSkull.class, way.normalize().multiply(0.9));
            skull.setYield(0);
            skull.setIsIncendiary(false);
        }
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WITHER_SHOOT, 2, 0.8f);
    }

    /** Changement de phase : des ombres se lèvent pour lui. */
    private void rise(List<Player> fighters) {
        hardcore.plugin().getServer().broadcast(hardcore.messages().get("heraut-phase", "phase", phase));
        int count = Math.min(10, 2 + fighters.size() + phase);
        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2 * i / count;
            Location at = boss.getLocation().add(4 * Math.cos(angle), 0.5, 4 * Math.sin(angle));
            if (!at.getBlock().isPassable()) at = boss.getLocation();
            boss.getWorld().spawn(at, WitherSkeleton.class, s -> {
                s.setPersistent(false);
                s.customName(Component.text("Ombre", NamedTextColor.GRAY));
                s.getPersistentDataContainer().set(shade, PersistentDataType.BYTE, (byte) 1);
                base(s, Attribute.SCALE, 0.7);
                s.setTarget(fighters.get(ThreadLocalRandom.current().nextInt(fighters.size())));
            });
        }
    }

    // ─── Dégâts et mort ─────────────────────────────────────────────────

    /** Seuls les coups des joueurs comptent : ni lave, ni lits, ni chute pour le vaincre sans combattre. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (boss == null || !event.getEntity().equals(boss) || event.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        if (!(event instanceof EntityDamageByEntityEvent hit) || hardcore.combat().attacker(hit) == null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (boss == null || !event.getEntity().equals(boss)) return;
        Player attacker = hardcore.combat().attacker(event);
        if (attacker != null) damage.merge(attacker.getUniqueId(), Math.min(event.getFinalDamage(), boss.getHealth()), Double::sum);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        Entity dead = event.getEntity();
        if (dead.getPersistentDataContainer().has(shade, PersistentDataType.BYTE)) {
            // Sinon chaque combat donnerait des crânes de Wither en série.
            event.getDrops().clear();
            return;
        }
        if (boss == null || !dead.equals(boss)) return;
        event.getDrops().clear();
        event.setDroppedExp(500);
        double total = damage.values().stream().mapToDouble(Double::doubleValue).sum();
        Map<UUID, Double> shares = new java.util.LinkedHashMap<>();
        if (total > 0) {
            damage.entrySet().stream().sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                    .forEach(e -> shares.put(e.getKey(), e.getValue() / total));
        }
        clear();
        victory.accept(shares);
    }

    void clear() {
        for (Player player : hardcore.plugin().getServer().getOnlinePlayers()) player.hideBossBar(bar);
        if (home != null) {
            home.getWorld().removePluginChunkTicket(1, 1, hardcore.plugin());
            for (WitherSkeleton each : new ArrayList<>(home.getWorld().getEntitiesByClass(WitherSkeleton.class))) {
                if (each.getPersistentDataContainer().has(shade, PersistentDataType.BYTE)) each.remove();
            }
        }
        if (boss != null && !boss.isDead()) boss.remove();
        boss = null;
        damage.clear();
    }
}
