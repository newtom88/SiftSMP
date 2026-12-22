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
                if (near(player, Cat.class) || near(player, Ocelot.class)) {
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
                if (world.getEnvironment() == World.Environment.NORMAL && !Race.isNight(world.getTime())) {
                    effect(player, PotionEffectType.WEAKNESS, 3, 0);
                }
                if (near(player, Creeper.class) || nearCreeperPlayer(player)) {
                    effect(player, PotionEffectType.SLOWNESS, 3, 1);
                }
            }
            default -> { }
        }
    }

    private void hurtByWater(Player player) {
        var config = module.plugin().getConfig();
        double damage = Math.max(0, config.getDouble("races.degats-eau"));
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

    private boolean near(Player player, Class<? extends org.bukkit.entity.Entity> type) {
        return !player.getWorld().getNearbyEntitiesByType(type, player.getLocation(), radius()).isEmpty();
    }

    private boolean nearCreeperPlayer(Player player) {
        return player.getWorld().getNearbyEntitiesByType(Player.class, player.getLocation(), radius()).stream()
                .anyMatch(other -> module.race(other) == Race.CREEPER && other.getGameMode() != GameMode.SPECTATOR);
    }

    private void angerGolems(Player player) {
        if (module.isProtected(player)) return;
        for (IronGolem golem : player.getWorld().getNearbyEntitiesByType(IronGolem.class, player.getLocation(), radius() * 2)) {
            if (golem.getTarget() == null && golem.hasLineOfSight(player)) golem.setTarget(player);
        }
    }

    private void scareVillagers(Player player) {
        Location from = player.getLocation();
        for (AbstractVillager villager : player.getWorld().getNearbyEntitiesByType(AbstractVillager.class, from, radius())) {
            if (villager.isSleeping()) continue;
            Vector away = villager.getLocation().toVector().subtract(from.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            villager.getPathfinder().moveTo(villager.getLocation().add(away.normalize().multiply(8)), 0.9);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTrade(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof AbstractVillager villager)) return;
        if (module.race(event.getPlayer()) != Race.ZOMBIE) return;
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
        int bonus = Math.clamp(module.plugin().getConfig().getInt("races.zombie-bonus-nuit"), 0, 500);
        event.setDamage(event.getDamage() * (1 + bonus / 100.0));
    }
}
