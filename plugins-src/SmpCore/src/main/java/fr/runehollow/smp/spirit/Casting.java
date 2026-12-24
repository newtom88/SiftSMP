package fr.runehollow.smp.spirit;

import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.teleport.SpotFinder;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Effets des sorts. Tout ce qui touche un autre joueur passe par de vrais dégâts, donc par toutes les protections. */
final class Casting {

    private final JavaPlugin plugin;
    private final ClanModule clans;
    /** Un bond protège de la chute jusqu'à cette heure. */
    private final Map<UUID, Long> leaping = new HashMap<>();

    Casting(JavaPlugin plugin, ClanModule clans) {
        this.plugin = plugin;
        this.clans = clans;
    }

    boolean landed(Player player) {
        Long until = leaping.remove(player.getUniqueId());
        return until != null && until > System.currentTimeMillis();
    }

    void forget(UUID player) {
        leaping.remove(player);
    }

    /** false s'il n'y a rien à viser : le sort n'est pas lancé. */
    boolean cast(Player player, Spell spell, int level) {
        Location at = player.getLocation();
        World world = at.getWorld();
        switch (spell) {
            case SOIN -> {
                player.heal(4 + 2 * level);
                world.spawnParticle(Particle.HEART, at.clone().add(0, 1.5, 0), 8, 0.4, 0.4, 0.4);
                world.playSound(at, Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.6f);
            }
            case BOND -> {
                Vector leap = at.getDirection().multiply(1.25 + 0.25 * level);
                player.setVelocity(leap.setY(Math.clamp(leap.getY() + 0.4, 0.4, 1.1)));
                leaping.put(player.getUniqueId(), System.currentTimeMillis() + 6000);
                world.spawnParticle(Particle.SOUL, at, 20, 0.3, 0.1, 0.3, 0.05);
                world.playSound(at, Sound.ENTITY_BREEZE_JUMP, 1, 1);
            }
            case ONDE -> {
                world.spawnParticle(Particle.SONIC_BOOM, at.clone().add(0, 1, 0), 1);
                world.playSound(at, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.7f, 1.4f);
                for (LivingEntity target : around(player, 5)) {
                    if (strike(player, target, 4 + 2 * level) == 0) continue;
                    Vector away = target.getLocation().toVector().subtract(at.toVector()).setY(0);
                    if (away.lengthSquared() < 0.01) away = at.getDirection().setY(0);
                    if (away.lengthSquared() > 0) target.setVelocity(away.normalize().multiply(1.3).setY(0.5));
                }
            }
            case BOUCLIER -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, level));
                world.playSound(at, Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1, 0.8f);
            }
            case GIVRE -> {
                world.spawnParticle(Particle.SNOWFLAKE, at.clone().add(0, 1, 0), 80, 2.5, 0.8, 2.5, 0.05);
                world.playSound(at, Sound.BLOCK_GLASS_BREAK, 1, 0.6f);
                for (LivingEntity target : around(player, 6)) {
                    if (strike(player, target, 2) > 0) target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40 + 20 * level, 3));
                }
            }
            case OMBRE -> {
                int ticks = 40 + 40 * level;
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, ticks, 0, false, false));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 0, false, false));
                world.spawnParticle(Particle.LARGE_SMOKE, at.clone().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0.02);
                world.playSound(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1, 0.8f);
            }
            case EVEIL -> {
                int ticks = Spell.awakening(level) * 20;
                player.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, ticks, 0));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 0));
                world.spawnParticle(Particle.SOUL_FIRE_FLAME, at.clone().add(0, 1, 0), 80, 0.5, 1, 0.5, 0.08);
                world.playSound(at, Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.6f);
            }
            case RALLIEMENT -> {
                int ticks = 60 + 40 * level;
                for (Player friend : world.getNearbyPlayers(at, 12)) {
                    if (!friend.equals(player) && !clans.registry().friends(player.getUniqueId(), friend.getUniqueId())) continue;
                    if (friend.isDead() || friend.getGameMode() != GameMode.SURVIVAL) continue;
                    friend.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, ticks, 1));
                    friend.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, 0));
                    world.spawnParticle(Particle.HAPPY_VILLAGER, friend.getLocation().add(0, 1, 0), 12, 0.4, 0.6, 0.4);
                }
                world.playSound(at, Sound.EVENT_RAID_HORN, 4, 1.4f);
            }
            case MINE -> {
                RayTraceResult hit = world.rayTraceBlocks(player.getEyeLocation(), at.getDirection(), 14, FluidCollisionMode.NEVER, true);
                if (hit == null) return false;
                Location spot = hit.getHitPosition().toLocation(world).add(hit.getHitBlockFace() == null ? new Vector() : hit.getHitBlockFace().getDirection().multiply(0.4));
                world.spawnParticle(Particle.SOUL_FIRE_FLAME, spot, 30, 0.2, 0.2, 0.2, 0.02);
                world.playSound(spot, Sound.ENTITY_CREEPER_PRIMED, 1, 1);
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    // Mort ou parti entre-temps : la mine s'éteint.
                    if (player.isOnline() && !player.isDead()) world.createExplosion(player, spot, 1.5f + 0.5f * level, false, false, true);
                }, 30);
            }
            case MORSURE -> {
                LivingEntity target = aimed(player, 5);
                if (target == null) return false;
                player.heal(strike(player, target, 3 + 2 * level) / 2);
                world.spawnParticle(Particle.DAMAGE_INDICATOR, target.getLocation().add(0, 1, 0), 10, 0.3, 0.4, 0.3, 0.1);
                world.playSound(at, Sound.ENTITY_ZOMBIE_ATTACK_IRON_DOOR, 0.6f, 1.6f);
            }
            case ECHANGE -> {
                LivingEntity target = aimed(player, 8 + 4 * level);
                if (target == null || target.isInsideVehicle() || heavy(target)) return false;
                Location there = target.getLocation();
                if (SpotFinder.forbidden(player, there)) return false;
                // Un demi-coeur : si une protection refuse le coup, elle refuse aussi l'échange.
                if (strike(player, target, 1) == 0 || target.isDead()) return true;
                player.leaveVehicle();
                if (!target.teleport(at) || !player.teleport(there)) return true;
                player.setFallDistance(0);
                for (Location each : new Location[]{at, there}) {
                    world.spawnParticle(Particle.PORTAL, each.clone().add(0, 1, 0), 40, 0.3, 0.6, 0.3);
                    world.playSound(each, Sound.ENTITY_ENDERMAN_TELEPORT, 1, 0.8f);
                }
            }
            case BRASIER -> {
                world.spawnParticle(Particle.FLAME, at.clone().add(0, 0.5, 0), 100, 2, 0.4, 2, 0.05);
                world.playSound(at, Sound.ITEM_FIRECHARGE_USE, 1, 0.7f);
                for (LivingEntity target : around(player, 5)) {
                    if (strike(player, target, 3 + level) > 0) target.setFireTicks(Math.max(target.getFireTicks(), 60 + 20 * level));
                }
            }
            case HURLEMENT -> {
                int ticks = 40 + 20 * level;
                world.playSound(at, Sound.ENTITY_PHANTOM_DEATH, 1.5f, 0.6f);
                world.spawnParticle(Particle.SCULK_SOUL, at.clone().add(0, 1, 0), 40, 2, 1, 2, 0.05);
                for (LivingEntity target : around(player, 8)) {
                    if (strike(player, target, 1) == 0) continue;
                    target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, ticks, 0));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, ticks, 0));
                }
            }
        }
        return true;
    }

    private static boolean foe(Player player, LivingEntity target) {
        return !target.equals(player) && (target instanceof Enemy || target instanceof Player other && other.getGameMode() == GameMode.SURVIVAL);
    }

    private static List<LivingEntity> around(Player player, double range) {
        List<LivingEntity> found = new ArrayList<>(player.getWorld().getNearbyLivingEntities(player.getLocation(), range));
        found.removeIf(target -> !foe(player, target));
        return found;
    }

    /** L'ennemi regardé, sans mur entre les deux. */
    private static LivingEntity aimed(Player player, double range) {
        RayTraceResult hit = player.getWorld().rayTraceEntities(player.getEyeLocation(), player.getLocation().getDirection(), range, 0.4,
                entity -> entity instanceof LivingEntity target && foe(player, target));
        return hit != null && hit.getHitEntity() instanceof LivingEntity target && player.hasLineOfSight(target) ? target : null;
    }

    /** Un boss ne se déplace pas comme un pion. */
    private static boolean heavy(LivingEntity target) {
        var life = target.getAttribute(Attribute.MAX_HEALTH);
        return life != null && !(target instanceof Player) && life.getValue() >= 150;
    }

    /** Dégâts vraiment subis. 0 si une protection (clan, spawn, débutant) les a refusés. */
    private static double strike(Player player, LivingEntity target, double damage) {
        double before = target.getHealth() + target.getAbsorptionAmount();
        target.damage(damage, player);
        return Math.max(0, before - target.getHealth() - target.getAbsorptionAmount());
    }
}
