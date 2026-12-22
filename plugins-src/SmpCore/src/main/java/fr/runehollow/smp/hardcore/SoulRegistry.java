package fr.runehollow.smp.hardcore;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Qui est mort, qui est vivant. Tout est gardé en mémoire et recopié sur disque.
 * Lecture possible depuis n'importe quel thread, écriture depuis le thread principal.
 */
public final class SoulRegistry {

    private final SoulStore store;
    private final Map<UUID, Soul> souls = new ConcurrentHashMap<>();

    public SoulRegistry(SoulStore store) throws Exception {
        this.store = store;
        for (Soul soul : store.loadAll()) souls.put(soul.id(), soul);
    }

    public Soul get(UUID id, String name) {
        Soul soul = souls.get(id);
        return soul != null ? soul : Soul.fresh(id, name);
    }

    public Optional<Soul> dead(UUID id) {
        return Optional.ofNullable(souls.get(id)).filter(s -> s.state() == Soul.State.DEAD);
    }

    /** Les morts, du plus récent au plus ancien. */
    public List<Soul> allDead() {
        return souls.values().stream().filter(s -> s.state() == Soul.State.DEAD)
                .sorted(Comparator.comparingLong(Soul::diedAt).reversed()).toList();
    }

    /** La casse exacte est prioritaire : en crack, "Tom" et "tom" sont deux joueurs. */
    public Optional<Soul> deadByName(String name) {
        List<Soul> found = allDead().stream().filter(s -> s.name().equalsIgnoreCase(name)).toList();
        return found.stream().filter(s -> s.name().equals(name)).findFirst()
                .or(() -> found.stream().findFirst());
    }

    /** La mémoire passe avant le disque : même si le disque échoue, le mort reste dehors. */
    public void die(UUID id, String name, String cause, long when, String place) throws Exception {
        if (dead(id).isPresent()) return;
        Soul soul = get(id, name).die(name, cause, when, place);
        souls.put(id, soul);
        store.save(soul);
    }

    /** Le disque passe avant la mémoire : en cas d'échec, rien ne change. */
    public boolean revive(UUID id, String by, boolean counted) throws Exception {
        Optional<Soul> current = dead(id);
        if (current.isEmpty()) return false;
        Soul soul = current.get().revive(by, counted);
        store.save(soul);
        souls.put(id, soul);
        return true;
    }

    public void settle(UUID id) throws Exception {
        Soul current = souls.get(id);
        if (current == null || current.state() != Soul.State.RETURNING) return;
        Soul soul = current.settle();
        store.save(soul);
        souls.put(id, soul);
    }
}
