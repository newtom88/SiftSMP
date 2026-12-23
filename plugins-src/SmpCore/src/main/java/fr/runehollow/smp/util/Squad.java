package fr.runehollow.smp.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Groupe de monstres attaché à un lieu : on sait combien il en reste, et qui les a tués. */
public final class Squad {

    private final NamespacedKey key;
    private final Location home;
    private final double leash;
    private final Set<UUID> alive = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();

    public Squad(NamespacedKey key, Location home, double leash) {
        this.key = key;
        this.home = home.clone();
        this.leash = leash;
    }

    /** Un point au sol autour du lieu. */
    public static Location around(Location center, double min, double max) {
        double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        double distance = ThreadLocalRandom.current().nextDouble(min, max);
        World world = center.getWorld();
        int x = (int) Math.floor(center.getX() + distance * Math.cos(angle));
        int z = (int) Math.floor(center.getZ() + distance * Math.sin(angle));
        return new Location(world, x + 0.5, world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1, z + 0.5);
    }

    /** health : points de vie, 0 pour garder ceux de Minecraft. name peut être null. */
    public <T extends Mob> void add(Class<T> type, String name, double health, double scale) {
        T mob = home.getWorld().spawn(around(home, 2, 7), type, m -> {
            m.setPersistent(false);
            m.setRemoveWhenFarAway(false);
            m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
            if (name != null) {
                m.customName(Component.text(name, NamedTextColor.RED));
                m.setCustomNameVisible(true);
            }
            var life = m.getAttribute(Attribute.MAX_HEALTH);
            if (health > 0 && life != null) {
                life.setBaseValue(health);
                m.setHealth(health);
            }
            var size = m.getAttribute(Attribute.SCALE);
            if (scale != 1 && size != null) size.setBaseValue(scale);
        });
        // Une autre règle, comme la zone du spawn, a pu refuser son apparition.
        if (mob.isValid()) alive.add(mob.getUniqueId());
    }

    /** true si ce monstre était des nôtres. */
    public boolean died(Entity mob, Player killer) {
        if (!alive.remove(mob.getUniqueId())) return false;
        if (killer != null) kills.merge(killer.getUniqueId(), 1, Integer::sum);
        return true;
    }

    /** Ceux qui s'éloignent trop reviennent. Retourne le nombre de monstres restants. */
    public int tick() {
        alive.removeIf(id -> {
            Entity mob = Bukkit.getEntity(id);
            if (mob == null || mob.isDead()) return true;
            if (mob.getLocation().distanceSquared(home) > leash * leash || mob.getY() < home.getWorld().getMinHeight()) mob.teleport(around(home, 2, 6));
            return false;
        });
        return alive.size();
    }

    public int size() {
        return alive.size();
    }

    public Map<UUID, Integer> kills() {
        return kills;
    }

    public void clear() {
        for (UUID id : alive) {
            Entity mob = Bukkit.getEntity(id);
            if (mob != null) mob.remove();
        }
        alive.clear();
    }
}
