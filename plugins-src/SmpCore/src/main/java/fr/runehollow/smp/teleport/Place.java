package fr.runehollow.smp.teleport;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/** Position enregistrable, même si le monde n'est pas chargé. */
public record Place(String name, String world, double x, double y, double z, float yaw, float pitch) {

    public static Place of(String name, Location at) {
        return new Place(name, at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), at.getYaw(), at.getPitch());
    }

    /** null si le monde n'existe plus. */
    public Location location() {
        World found = Bukkit.getWorld(world);
        return found == null ? null : new Location(found, x, y, z, yaw, pitch);
    }
}
