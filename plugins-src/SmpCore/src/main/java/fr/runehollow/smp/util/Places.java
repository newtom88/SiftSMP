package fr.runehollow.smp.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/** Un lieu en une ligne de texte : "monde;x;y;z;yaw;pitch". */
public final class Places {

    private Places() {
    }

    public static String write(Location at) {
        return at.getWorld().getName() + ";" + at.getX() + ";" + at.getY() + ";" + at.getZ() + ";" + at.getYaw() + ";" + at.getPitch();
    }

    /** null si le monde n'existe plus ou si le texte est abîmé. */
    public static Location read(String text) {
        String[] parts = text.split(";");
        World world = parts.length == 6 ? Bukkit.getWorld(parts[0]) : null;
        if (world == null) return null;
        try {
            return new Location(world, Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Double.parseDouble(parts[3]),
                    Float.parseFloat(parts[4]), Float.parseFloat(parts[5]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** "monde 12 64 -30" */
    public static String readable(String text) {
        Location at = read(text);
        return at == null ? "lieu inconnu" : at.getWorld().getName() + " " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ();
    }
}
