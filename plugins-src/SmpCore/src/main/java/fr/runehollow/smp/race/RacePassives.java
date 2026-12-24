package fr.runehollow.smp.race;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Ocelot;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** Forces et faiblesses permanentes, vérifiées chaque seconde. */
public final class RacePassives implements Listener {

    private final RaceModule module;

    public RacePassives(RaceModule module) {
        this.module = module;
    }

    public void tick(Player player) {
        Race race = module.race(player);
        if (race == null || player.isDead()) return;
        if (race == Race.PHANTOM) module.wings().equip(player);
        if (race == Race.BLAZE) effect(player, PotionEffectType.FIRE_RESISTANCE, 15, 0);
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return;

        if (race.hatesWater() && player.isInWaterOrRain()) hurtByWater(player);
        switch (race) {
            case CREEPER -> {
                double range = radius() * module.skills().weakness(player);
                if (near(player, Cat.class, range) || near(player, Ocelot.class, range)) {
                    effect(player, PotionEffectType.WEAKNESS, 3, 0);
                }
                angerGolems(player);
            }
            case ZOMBIE -> {
                angerGolems(player);
                scareVillagers(player);
            }
            case PHANTOM -> {
                World world = player.getWorld();
                if (world.getEnvironment() == World.Environment.NORMAL && !Race.isNight(world.getTime())
                        && module.skills().level(player, RaceTree.Branch.VOLONTE) < RaceTree.DEPTH) {
                    effect(player, PotionEffectType.WEAKNESS, 3, 0);
                }
                // 30 s : en dessous de 10 s, l'écran clignoterait.
                if (RaceMasteries.night(world) && module.skills().has(player, Mastery.NOCTURNE)) effect(player, PotionEffectType.NIGHT_VISION, 30, 0);
                double fear = radius() * module.skills().weakness(player);
                if (near(player, Creeper.class, fear) || nearCreeperPlayer(player, fear)) {
                    effect(player, PotionEffectType.SLOWNESS, 3, 1);
                }
            }
            default -> { }
        }
    }

    private void hurtByWater(Player player) {
        var config = module.plugin().getConfig();
        double damage = Math.max(0, config.getDouble("races.degats-eau")) * module.skills().weakness(player);
        if (!config.getBoolean("races.eau-mortelle")) damage = Race.harmless(damage, player.getHealth());
        if (damage > 0) player.damage(damage);
    }

    /** Bien nourri, on regagne autant de vie que l'eau en retire : pas de soin naturel une fois mouillé. */
    @EventHandler(ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent event) {
        if (event.getRegainReason() != EntityRegainHealthEvent.RegainReason.SATIATED) return;
        if (!(event.getEntity() instanceof Player player)) return;
        Race race = module.race(player);
        if (race != null && race.hatesWater() && player.isInWaterOrRain()) event.setCancelled(true);
    }

    /** Effet court renouvelé avant la fin : il disparaît tout seul quand la cause cesse. */
    private static void effect(Player player, PotionEffectType type, int seconds, int level) {
        PotionEffect current = player.getPotionEffect(type);
        if (current != null && current.getAmplifier() >= level
                && (current.isInfinite() || current.getDuration() > seconds * 20 / 2)) return;
        player.addPotionEffect(new PotionEffect(type, seconds * 20, level, true, false, true));
    }

    private double radius() {
        return Math.clamp(module.plugin().getConfig().getDouble("races.rayon"), 1, 32);
    }

    private static boolean near(Player player, Class<? extends org.bukkit.entity.Entity> type, double range) {
        return !player.getWorld().getNearbyEntitiesByType(type, player.getLocation(), range).isEmpty();
    }

    private boolean nearCreeperPlayer(Player player, double range) {
        return player.getWorld().getNearbyEntitiesByType(Player.class, player.getLocation(), range).stream()
                .anyMatch(other -> module.race(other) == Race.CREEPER && other.getGameMode() != GameMode.SPECTATOR);
    }

    private void angerGolems(Player player) {
        if (module.isProtected(player)) return;
        for (IronGolem golem : player.getWorld().getNearbyEntitiesByType(IronGolem.class, player.getLocation(),
                radius() * 2 * module.skills().weakness(player))) {
            if (golem.getTarget() == null && golem.hasLineOfSight(player)) golem.setTarget(player);
        }
    }

    /** Zombie au bout de la branche Volonté : les villageois l'acceptent. */
    private boolean friendly(Player player) {
        return module.skills().level(player, RaceTree.Branch.VOLONTE) == RaceTree.DEPTH;
    }

    private void scareVillagers(Player player) {
        if (friendly(player)) return;
        Location from = player.getLocation();
        for (AbstractVillager villager : player.getWorld().getNearbyEntitiesByType(AbstractVillager.class, from,
                radius() * module.skills().weakness(player))) {
            if (villager.isSleeping()) continue;
            Vector away = villager.getLocation().toVector().subtract(from.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            villager.getPathfinder().moveTo(villager.getLocation().add(away.normalize().multiply(8)), 0.9);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTrade(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof AbstractVillager villager)) return;
        if (module.race(event.getPlayer()) != Race.ZOMBIE || friendly(event.getPlayer())) return;
        event.setCancelled(true);
        villager.getWorld().playSound(villager.getLocation(), Sound.ENTITY_VILLAGER_NO, 1, 1);
        event.getPlayer().sendMessage(module.messages().get("race-villageois"));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || module.race(player) != Race.ZOMBIE) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getCause() != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;
        World world = player.getWorld();
        if (world.getEnvironment() != World.Environment.NORMAL || !Race.isNight(world.getTime())) return;
        int bonus = Math.clamp(module.plugin().getConfig().getInt("races.zombie-bonus-nuit"), 0, 500)
                + module.skills().nightBonus(player);
        event.setDamage(event.getDamage() * (1 + bonus / 100.0));
    }
}
