package fr.runehollow.smp.beyond;

import fr.runehollow.smp.util.Attempts;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Éclats du Vide : la monnaie d'après le dragon. Gardés après la mort. */
public final class Shards {

    private final BeyondStore store;
    private final Attempts attempts;
    private final Map<UUID, Integer> amounts = new HashMap<>();

    Shards(BeyondStore store, Attempts attempts) throws SQLException {
        this.store = store;
        this.attempts = attempts;
        amounts.putAll(store.shards());
    }

    public int of(UUID player) {
        return amounts.getOrDefault(player, 0);
    }

    /** Écrit tout de suite. false si rien n'a pu être enregistré. */
    public boolean add(UUID player, int amount) {
        int next = Math.max(0, of(player) + amount);
        return attempts.run(null, () -> {
            store.shards(player, next);
            amounts.put(player, next);
        });
    }

    /** false s'il n'y en a pas assez : rien n'est alors pris. */
    public boolean spend(UUID player, int amount) {
        return amount == 0 || of(player) >= amount && add(player, -amount);
    }
}
