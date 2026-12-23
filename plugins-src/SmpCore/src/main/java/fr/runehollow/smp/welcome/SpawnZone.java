package fr.runehollow.smp.welcome;

import fr.runehollow.smp.claim.Claim;
import fr.runehollow.smp.hardcore.CombatTracker;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.util.ActionBar;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;

/**
 * Le spawn : les blocs sont protégés comme un claim (voir ClaimRegistry.zone). Ici, ni dégâts ni monstres.
 * Un joueur déjà en combat n'est pas protégé : on ne fuit pas un duel en courant au spawn.
 */
final class SpawnZone implements Listener {

    private final WelcomeModule module;
    private int radius;

    SpawnZone(WelcomeModule module) {
        this.module = module;
    }

    /** 0 : aucune protection. */
    void radius(int blocks) {
        radius = Math.max(0, blocks);
    }

    int radius() {
        return radius;
    }

    private static Location center() {
        World world = SpotFinder.world(World.Environment.NORMAL);
        return world == null ? null : world.getSpawnLocation();
    }

    /** Par chunks entiers, comme les claims : bâtiments et protection ont la même frontière. */
    boolean covers(Claim.Spot spot) {
        Location center = radius == 0 ? null : center();
        if (center == null || !center.getWorld().getName().equals(spot.world())) return false;
        // Point du chunk le plus proche du centre.
        double dx = Math.clamp(center.getX(), spot.x() * 16.0, spot.x() * 16.0 + 16) - center.getX();
        double dz = Math.clamp(center.getZ(), spot.z() * 16.0, spot.z() * 16.0 + 16) - center.getZ();
        return dx * dx + dz * dz < (double) radius * radius;
    }

    boolean covers(Location at) {
        return radius > 0 && covers(new Claim.Spot(at.getWorld().getName(), at.getBlockX() >> 4, at.getBlockZ() >> 4));
    }

    boolean shelters(Player player) {
        return safe(player);
    }

    private boolean safe(Player player) {
        return covers(player.getLocation()) && !module.combat().inCombat(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID || event.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        if (event.getEntity() instanceof Player player && safe(player)) event.setCancelled(true);
    }

    /** Tirer sur quelqu'un depuis la zone sûre est interdit aussi. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        CombatTracker combat = module.combat();
        Player attacker = combat.attacker(event);
        if (attacker == null || attacker.equals(victim) || !safe(attacker)) return;
        event.setCancelled(true);
        ActionBar.show(attacker, module.messages().get("spawn-paix"));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (!(event.getEntity() instanceof Enemy) || !covers(event.getLocation())) return;
        switch (event.getSpawnReason()) {
            case CUSTOM, COMMAND, SPAWNER_EGG -> { }
            default -> event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (event.getEntity() instanceof Enemy && event.getTarget() instanceof Player player && safe(player)) event.setCancelled(true);
    }

    /** Ceux qui entrent à pied disparaissent. Un monstre nommé est gardé : c'est sûrement un décor. */
    void sweep() {
        Location center = radius == 0 ? null : center();
        if (center == null || !center.isChunkLoaded()) return;
        for (Enemy enemy : center.getWorld().getNearbyEntitiesByType(Enemy.class, center, radius + 16, 400, radius + 16)) {
            if (enemy.customName() == null && covers(enemy.getLocation())) enemy.remove();
        }
    }
}
