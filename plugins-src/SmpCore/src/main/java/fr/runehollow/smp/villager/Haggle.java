package fr.runehollow.smp.villager;

/** Calculs d'échange, identiques à ceux de Minecraft, sans dépendance au serveur. */
public final class Haggle {

    /** XP de villageois pour passer aux niveaux 2, 3, 4 et 5. */
    private static final int[] LEVELS = {10, 70, 150, 250};

    private Haggle() {
    }

    /**
     * Prix du premier objet demandé. "reputation" baisse le prix (soigné, bon client) ou l'augmente
     * (frappé). "hero" : niveau de Héros du village, -1 sans l'effet.
     */
    public static int price(int base, int maxStack, float multiplier, int reputation, int hero) {
        int special = -(int) Math.floor(reputation * multiplier);
        if (hero >= 0) special -= Math.max(1, (int) Math.floor((0.3 + 0.0625 * hero) * base));
        return Math.clamp(base + special, 1, Math.max(1, maxStack));
    }

    /** Niveau mérité avec cette XP, sans jamais redescendre. */
    public static int level(int current, int experience) {
        int level = Math.clamp(current, 1, 5);
        while (level < 5 && experience >= LEVELS[level - 1]) level++;
        return level;
    }

    /** Millisecondes avant le prochain réassort, 0 s'il est dû. */
    public static long restockIn(long last, long now, long delay) {
        return Math.max(0, last + delay - now);
    }
}
