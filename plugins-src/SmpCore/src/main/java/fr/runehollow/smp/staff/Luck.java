package fr.runehollow.smp.staff;

import java.util.TreeMap;

/** Blocs minés par un joueur : au total, et sur la dernière heure pour les alertes. Sans dépendance au serveur. */
public final class Luck {

    /** DEEP : roche sous Y 16. NETHER : roche du Nether sous Y 32. Là où se trouvent diamants et débris. */
    public enum Kind { DEEP, DIAMOND, NETHER, DEBRIS }

    private static final int WINDOW = 60;

    private final String name;
    private final long[] totals;
    private final TreeMap<Long, int[]> minutes = new TreeMap<>();

    public Luck(String name, long deep, long diamonds, long nether, long debris) {
        this.name = name;
        this.totals = new long[]{deep, diamonds, nether, debris};
    }

    public String name() {
        return name;
    }

    public void add(Kind kind, long minute) {
        totals[kind.ordinal()]++;
        minutes.computeIfAbsent(minute, m -> new int[Kind.values().length])[kind.ordinal()]++;
        minutes.headMap(minute - WINDOW + 1).clear();
    }

    public long total(Kind kind) {
        return totals[kind.ordinal()];
    }

    public long recent(Kind kind, long minute) {
        return minutes.tailMap(minute - WINDOW + 1).values().stream().mapToLong(m -> m[kind.ordinal()]).sum();
    }

    /** Minerais pour 100 blocs minés, minerais compris. */
    public static double percent(long ores, long rock) {
        return ores + rock == 0 ? 0 : 100.0 * ores / (ores + rock);
    }

    public double percent(Kind ore, Kind rock) {
        return percent(total(ore), total(rock));
    }

    /** Assez de minerais pour juger, et bien plus que ce que donne la roche. */
    public boolean suspicious(Kind ore, Kind rock, long minute, int minimum, double limit) {
        long found = recent(ore, minute);
        return found >= Math.max(1, minimum) && percent(found, recent(rock, minute)) >= limit;
    }
}
