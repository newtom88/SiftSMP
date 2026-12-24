package fr.runehollow.smp.race;

import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.concurrent.ThreadLocalRandom;

/** Effets des maîtrises qui répondent à un combat. Les autres sont dans le pouvoir ou l'attribut concerné. */
final class RaceMasteries implements Listener {

    private final RaceModule module;

    RaceMasteries(RaceModule module) {
        this.module = module;
    }

    private boolean has(Object who, Mastery mastery) {
        return who instanceof Player player && module.skills().has(player, mastery);
    }

    private static boolean melee(EntityDamageEvent event) {
        return event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || event.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK;
    }

    static boolean night(World world) {
        return world.getEnvironment() == World.Environment.NORMAL && Race.isNight(world.getTime());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!melee(event) || !(event.getDamager() instanceof Player player)) return;
        if (player.isGliding() && has(player, Mastery.RAPACE)) event.setDamage(event.getDamage() * 1.15);
        else if (night(player.getWorld()) && has(player, Mastery.NOCTURNE)) event.setDamage(event.getDamage() * 1.1);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.getCause() == EntityDamageEvent.DamageCause.VOID
                || event.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.PROJECTILE && has(player, Mastery.INSAISISSABLE)
                && ThreadLocalRandom.current().nextInt(5) == 0) {
            event.setCancelled(true);
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.6f);
            return;
        }
        var life = player.getAttribute(Attribute.MAX_HEALTH);
        if (life != null && player.getHealth() < life.getValue() * 0.3 && has(player, Mastery.INCREVABLE)) event.setDamage(event.getDamage() * 0.8);
    }

    /** Seulement si le coup a porté : les protections de clan et de spawn passent avant. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLanded(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity target) || event.getFinalDamage() <= 0 || target.equals(event.getDamager())) return;
        if (melee(event) && has(event.getDamager(), Mastery.CONTAGION)) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 0));
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION && has(event.getDamager(), Mastery.ARTIFICIER)) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer != null && !killer.isDead() && !killer.equals(event.getEntity()) && event.getEntity().getFireTicks() > 0
                && has(killer, Mastery.PHENIX)) killer.heal(4);
    }
}
