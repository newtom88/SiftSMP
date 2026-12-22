package fr.runehollow.smp.teleport;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Demandes /tpa et /tpahere en attente. Un joueur n'a qu'une demande envoyée à la fois. */
public final class Requests {

    /** here = false : "from" veut aller vers "to". here = true : "from" veut faire venir "to". */
    public record Request(UUID from, UUID to, boolean here, long expiresAt) {
    }

    private final List<Request> pending = new ArrayList<>();

    /** Remplace la demande précédente. Retourne false si la même attend déjà. */
    public boolean send(UUID from, UUID to, boolean here, long now, long expiresAt) {
        purge(now);
        if (pending.stream().anyMatch(r -> r.from().equals(from) && r.to().equals(to) && r.here() == here)) return false;
        pending.removeIf(r -> r.from().equals(from));
        pending.add(new Request(from, to, here, expiresAt));
        return true;
    }

    /** Retire et retourne la demande de "from", ou la plus récente si "from" est null. */
    public Optional<Request> take(UUID to, UUID from, long now) {
        purge(now);
        Optional<Request> found = pending.stream()
                .filter(r -> r.to().equals(to) && (from == null || r.from().equals(from)))
                .max(Comparator.comparingLong(Request::expiresAt));
        found.ifPresent(pending::remove);
        return found;
    }

    public void forget(UUID player) {
        pending.removeIf(r -> r.from().equals(player) || r.to().equals(player));
    }

    private void purge(long now) {
        pending.removeIf(r -> r.expiresAt() <= now);
    }
}
