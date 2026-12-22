package fr.runehollow.smp.job;

/** Courbe d'XP sur 20 niveaux. L'XP est comptée en centièmes, pour que les bonus en % soient exacts. */
public final class Levels {

    public static final int MAX = 20;
    /** TOTAL[n] : XP totale, en centièmes, pour être au niveau n. */
    private static final long[] TOTAL = new long[MAX + 1];

    static {
        for (int level = 2; level <= MAX; level++) TOTAL[level] = TOTAL[level - 1] + need(level - 1) * 100;
    }

    private Levels() {
    }

    /** Points d'XP pour passer du niveau donné au suivant : 200, 606, 1159... 22 226. */
    public static long need(int level) {
        return Math.round(200 * Math.pow(level, 1.6));
    }

    public static long total(int level) {
        return TOTAL[Math.clamp(level, 1, MAX)];
    }

    public static int level(long xp) {
        int level = 1;
        while (level < MAX && xp >= TOTAL[level + 1]) level++;
        return level;
    }

    /** Avancement vers le niveau suivant, de 0 à 100. */
    public static int percent(long xp) {
        int level = level(xp);
        return level == MAX ? 100 : (int) ((xp - TOTAL[level]) / need(level));
    }
}
