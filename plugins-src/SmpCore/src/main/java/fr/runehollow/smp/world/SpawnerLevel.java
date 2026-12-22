package fr.runehollow.smp.world;

/** Vitesse d'un spawner selon son niveau. Le niveau 1 est celui de Minecraft. Délais en ticks. */
public record SpawnerLevel(int minDelay, int maxDelay, int count, int nearby) {

    private static final SpawnerLevel[] LEVELS = {
            new SpawnerLevel(200, 800, 4, 6),
            new SpawnerLevel(160, 640, 4, 8),
            new SpawnerLevel(130, 500, 5, 10),
            new SpawnerLevel(100, 400, 5, 12),
            new SpawnerLevel(80, 300, 6, 14)};

    public static final int MAX = LEVELS.length;

    public static SpawnerLevel of(int level) {
        return LEVELS[Math.clamp(level, 1, MAX) - 1];
    }

    /** Créatures par minute, en moyenne, quand tout va bien. */
    public int perMinute() {
        return Math.round(count * 1200f / ((minDelay + maxDelay) / 2f));
    }
}
