package fr.runehollow.smp.job;

/** Courbe d'XP. L'XP est comptée en dixièmes, pour que les +10 % de l'Humain soient exacts. */
public final class Levels {

    public static final int MAX = 100;
    /** TOTAL[n] : XP totale, en dixièmes, pour être au niveau n. */
    private static final long[] TOTAL = new long[MAX + 1];

    static {
        for (int level = 2; level <= MAX; level++) TOTAL[level] = TOTAL[level - 1] + need(level - 1);
    }

    private Levels() {
    }

    /** Dixièmes d'XP pour passer du niveau donné au suivant. */
    public static long need(int level) {
        return (100 + 10L * level + (long) level * level) * 10;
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
        return level == MAX ? 100 : (int) ((xp - TOTAL[level]) * 100 / need(level));
    }

    /** Un niveau rapporte 1 % d'argent en plus. "money" est en millièmes. */
    public static long pay(long money, int level) {
        return money * (100 + level) / 100;
    }

    /** Valeur d'un bonus qui grandit jusqu'à "max" au niveau 100. */
    public static double perk(int level, double max) {
        return Math.max(0, max) * Math.clamp(level, 0, MAX) / MAX;
    }

    public static int anvilCost(int cost, int level, double maxPercent) {
        double percent = Math.min(90, perk(level, maxPercent));
        return cost <= 1 ? cost : Math.max(1, (int) Math.ceil(cost * (1 - percent / 100)));
    }
}
