package fr.runehollow.smp.claim;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Qui possède quel chunk. Le disque passe avant la mémoire. */
public final class ClaimRegistry {

    /** Propriétaire fictif de la zone de spawn. */
    public static final UUID SPAWN = new UUID(0, 1);

    /** Propriétaire fictif des lieux publics : personne ne peut y claim ni y casser. */
    public static final UUID PUBLIC = new UUID(0, 2);

    private final ClaimStore store;
    private Predicate<Claim.Spot> reserved = spot -> false;
    private Predicate<Claim.Spot> zone = spot -> false;
    private boolean zoned;
    private final Map<Claim.Spot, Claim> claims = new HashMap<>();
    private final Map<UUID, Long> excess;

    public ClaimRegistry(ClaimStore store) throws SQLException {
        this.store = store;
        for (Claim claim : store.claims()) claims.put(claim.spot(), claim);
        this.excess = store.excess();
    }

    /** 1 de base, puis 1 tous les "step" membres. Au-delà de "maxMembers", les morts ne comptent plus. */
    public static int limit(int members, int maxMembers, int base, int step) {
        return Math.max(0, base) + Math.min(members, maxMembers) / Math.max(1, step);
    }

    /** null si le chunk est libre. */
    public UUID owner(Claim.Spot spot) {
        if (zone.test(spot)) return SPAWN;
        if (reserved.test(spot)) return PUBLIC;
        Claim claim = claims.get(spot);
        return claim == null ? null : claim.clan();
    }

    public boolean isEmpty() {
        return claims.isEmpty() && !zoned;
    }

    public void reserve(Predicate<Claim.Spot> covers) {
        reserved = covers;
        zoned = true;
    }

    public void zone(Predicate<Claim.Spot> covers) {
        zone = covers;
        zoned = true;
    }

    /** Du plus ancien au plus récent. */
    public List<Claim> of(UUID clan) {
        return claims.values().stream().filter(c -> c.clan().equals(clan))
                .sorted(Comparator.comparingLong(Claim::at)).toList();
    }

    /** false si le chunk est déjà pris ou la limite atteinte. */
    public boolean claim(Claim.Spot spot, UUID clan, int limit, long now) throws SQLException {
        if (owner(spot) != null || of(clan).size() >= limit) return false;
        Claim claim = new Claim(spot, clan, now);
        store.add(claim);
        claims.put(spot, claim);
        return true;
    }

    public void release(Claim.Spot spot) throws SQLException {
        store.remove(spot);
        claims.remove(spot);
    }

    public void releaseAll(UUID clan) throws SQLException {
        store.removeAll(clan);
        claims.values().removeIf(c -> c.clan().equals(clan));
        excess.remove(clan);
    }

    /** Supprime les claims des clans disparus. */
    public void prune(Predicate<UUID> exists) throws SQLException {
        for (UUID clan : claims.values().stream().map(Claim::clan).distinct().toList()) {
            if (!exists.test(clan)) releaseAll(clan);
        }
    }

    public enum Excess { NONE, STARTED, WAITING, RELEASED }

    /**
     * Un clan qui perd des membres peut dépasser sa limite. Il a "delay" pour réagir,
     * puis ses claims les plus récents sont libérés.
     */
    public Excess checkExcess(UUID clan, int limit, long now, long delay) throws SQLException {
        List<Claim> owned = of(clan);
        if (owned.size() <= limit) {
            if (excess.containsKey(clan)) {
                store.setExcess(clan, 0);
                excess.remove(clan);
            }
            return Excess.NONE;
        }
        Long since = excess.get(clan);
        if (since == null) {
            store.setExcess(clan, now);
            excess.put(clan, now);
            return Excess.STARTED;
        }
        if (now - since < delay) return Excess.WAITING;
        for (Claim claim : new ArrayList<>(owned.subList(limit, owned.size()))) release(claim.spot());
        store.setExcess(clan, 0);
        excess.remove(clan);
        return Excess.RELEASED;
    }
}
