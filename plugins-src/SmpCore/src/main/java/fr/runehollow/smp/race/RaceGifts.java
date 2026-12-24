package fr.runehollow.smp.race;

import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetEvent.TargetReason;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.potion.PotionEffectType;

import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Petits avantages permanents de chaque race, qui répondent à un événement. */
final class RaceGifts implements Listener {

    /** Un monstre frappé, ou dont un proche est frappé, se défend quand même. */
    private static final Set<TargetReason> REVENGE = EnumSet.of(TargetReason.TARGET_ATTACKED_ENTITY,
            TargetReason.TARGET_ATTACKED_NEARBY_ENTITY, TargetReason.REINFORCEMENT_TARGET);

    private final RaceModule module;

    RaceGifts(RaceModule module) {
        this.module = module;
    }

    private Race race(Object who) {
        return who instanceof Player player ? module.race(player) : null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        Race race = race(event.getTarget());
        if (race != null && race.kin(event.getEntityType().name()) && !REVENGE.contains(event.getReason())
                // Une créature nommée est un boss ou un animal de compagnie : elle garde son caractère.
                && event.getEntity().customName() == null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent event) {
        if (race(event.getEntity()) != Race.HUMAIN || event.getFoodLevel() >= event.getEntity().getFoodLevel()) return;
        if (ThreadLocalRandom.current().nextInt(100) < 30) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Race race = race(event.getEntity());
        if (race == null) return;
        boolean blast = event.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION
                || event.getCause() == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION;
        if (race == Race.CREEPER && blast) event.setDamage(event.getDamage()
                * (event.getEntity() instanceof Player player && module.skills().has(player, Mastery.BLINDAGE) ? 0.3 : 0.6));
        if (race == Race.PHANTOM && event.getCause() == EntityDamageEvent.DamageCause.FLY_INTO_WALL) event.setDamage(event.getDamage() * 0.5);
        if (race == Race.ENDER && event.getCause() == EntityDamageEvent.DamageCause.FALL
                && event.getDamageSource().getDamageType().equals(org.bukkit.damage.DamageType.ENDER_PEARL)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || race(event.getDamager()) != Race.BLAZE) return;
        // Seulement si le coup a porté : les protections de clan et de spawn passent avant.
        if (event.getEntity() instanceof LivingEntity target && event.getFinalDamage() > 0) {
            boolean inferno = event.getDamager() instanceof Player player && module.skills().has(player, Mastery.INFERNO);
            target.setFireTicks(Math.max(target.getFireTicks(), inferno ? 120 : 60));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        if (event.getItem().getType() != Material.ROTTEN_FLESH || race(player) != Race.ZOMBIE) return;
        // Au tick suivant : Minecraft applique d'abord sa propre faim.
        module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> {
            if (!player.isOnline() || player.isDead()) return;
            player.removePotionEffect(PotionEffectType.HUNGER);
            player.setFoodLevel(Math.min(20, player.getFoodLevel() + 4));
            player.setSaturation(Math.min(player.getFoodLevel(), player.getSaturation() + 6));
        });
    }
}
