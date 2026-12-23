package fr.runehollow.smp.lag;

import java.util.ArrayDeque;

/** Mesure le rythme réel du serveur, sans dépendance à Minecraft. Un tick normal dure 50 ms. */
final class LagClock {

    private static final int TICKS = 40;

    private final ArrayDeque<Long> ticks = new ArrayDeque<>();
    private long stalledAt = Long.MIN_VALUE / 2;

    /** Appelé à chaque tick. freeze : durée d'un tick, en ms, à partir de laquelle le serveur était figé. */
    void tick(long now, long freeze) {
        if (!ticks.isEmpty() && now - ticks.getLast() >= freeze) stalledAt = now;
        ticks.addLast(now);
        while (ticks.size() > TICKS + 1) ticks.removeFirst();
    }

    /** Ticks par seconde sur les 40 derniers, 20 tant qu'il n'y en a pas assez. */
    double tps(long now) {
        if (ticks.size() <= TICKS) return 20;
        return Math.min(20, TICKS * 1000.0 / Math.max(1, now - ticks.getFirst()));
    }

    boolean lagging(long now, double limit, long memory) {
        return now - stalledAt <= memory || tps(now) < limit;
    }
}
