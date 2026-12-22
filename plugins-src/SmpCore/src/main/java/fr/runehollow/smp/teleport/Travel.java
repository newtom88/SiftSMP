package fr.runehollow.smp.teleport;

import java.util.random.RandomGenerator;

/** Calculs de téléportation, sans dépendance à Minecraft. */
public final class Travel {

    private Travel() {
    }

    /** Point au hasard entre deux rayons, réparti sur la surface et non entassé au centre. */
    public static int[] randomPoint(RandomGenerator random, int centerX, int centerZ, int min, int max) {
        double low = Math.max(0, Math.min(min, max));
        double high = Math.max(1, max);
        double distance = Math.sqrt(low * low + random.nextDouble() * (high * high - low * low));
        double angle = random.nextDouble() * 2 * Math.PI;
        return new int[]{centerX + (int) (distance * Math.cos(angle)), centerZ + (int) (distance * Math.sin(angle))};
    }

    /** 3 725 000 ms -> "1 h 02 min", 65 000 -> "1 min 05 s", 900 -> "1 s" */
    public static String duration(long millis) {
        long seconds = Math.max(0, (millis + 999) / 1000);
        if (seconds >= 3600) return String.format("%d h %02d min", seconds / 3600, seconds % 3600 / 60);
        if (seconds >= 60) return String.format("%d min %02d s", seconds / 60, seconds % 60);
        return seconds + " s";
    }

    public static boolean validHome(String name) {
        return name.matches("[a-z0-9_-]{1,16}");
    }
}
