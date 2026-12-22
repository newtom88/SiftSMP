package fr.runehollow.smp.clan;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Demandes temporaires d'un identifiant vers un autre (invitations, alliances). */
public final class Pending {

    private record Key(UUID from, UUID to) {
    }

    private final Map<Key, Long> requests = new HashMap<>();

    public void add(UUID from, UUID to, long expiresAt) {
        requests.put(new Key(from, to), expiresAt);
    }

    /** Retire la demande et retourne true si elle était encore valable. */
    public boolean take(UUID from, UUID to, long now) {
        Long end = requests.remove(new Key(from, to));
        return end != null && end > now;
    }

    public List<UUID> sendersTo(UUID to, long now) {
        requests.values().removeIf(end -> end <= now);
        return requests.keySet().stream().filter(k -> k.to().equals(to)).map(Key::from).toList();
    }
}
