package fr.runehollow.smp.villager;

/** Nombre d'échanges avant la pause, sans dépendance au serveur. Une limite de 0 = aucune. */
public final class TradeLimit {

    /** Stock affiché quand il n'y a pas de limite. */
    static final int UNLIMITED = 1_000_000;

    private TradeLimit() {
    }

    /** Échanges restants, toujours au moins un : la pause est gérée à part. */
    public static int left(int done, int limit) {
        return limit <= 0 ? UNLIMITED : Math.max(1, limit - done);
    }

    public static boolean reached(int done, int limit) {
        return limit > 0 && done >= limit;
    }
}
