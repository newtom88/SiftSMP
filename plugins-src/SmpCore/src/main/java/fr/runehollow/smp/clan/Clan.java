package fr.runehollow.smp.clan;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Un clan en mémoire. Seul ClanRegistry le modifie. L'identifiant sert aussi de compte en banque. */
public final class Clan {

    public record Member(UUID id, String name, Role role, long joinedAt) {
        Member with(Role newRole) {
            return new Member(id, name, newRole, joinedAt);
        }
    }

    private final UUID id;
    private final String name;
    private final String tag;
    final Map<UUID, Member> members = new LinkedHashMap<>();
    final Set<UUID> allies = new HashSet<>();

    Clan(UUID id, String name, String tag) {
        this.id = id;
        this.name = name;
        this.tag = tag;
    }

    public UUID id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String tag() {
        return tag;
    }

    public Set<UUID> allies() {
        return Collections.unmodifiableSet(allies);
    }

    public Collection<Member> members() {
        return Collections.unmodifiableCollection(members.values());
    }

    public Optional<Member> member(UUID player) {
        return Optional.ofNullable(members.get(player));
    }

    public Optional<Member> memberByName(String text) {
        return members.values().stream().filter(m -> m.name().equalsIgnoreCase(text)).findFirst();
    }

    /** Les plus gradés d'abord, puis les plus anciens. */
    public List<Member> ranked() {
        return members.values().stream().sorted(Comparator.comparing(Member::role).reversed()
                .thenComparing(Member::joinedAt)).toList();
    }

    public long living(Predicate<UUID> alive) {
        return members.keySet().stream().filter(alive).count();
    }
}
