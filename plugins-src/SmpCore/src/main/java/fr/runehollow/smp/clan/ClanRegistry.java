package fr.runehollow.smp.clan;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/** Règles des clans. Le disque passe toujours avant la mémoire : en cas d'échec, rien ne change. */
public final class ClanRegistry {

    /** Effet d'une mort sur un clan. "leader" est le nouveau chef, ou null s'il n'a pas changé. */
    public record Fate(Clan clan, boolean extinct, Clan.Member leader) {
    }

    private final ClanStore store;
    private final Map<UUID, Clan> clans;

    public ClanRegistry(ClanStore store) throws SQLException {
        this.store = store;
        this.clans = store.load();
    }

    public Collection<Clan> all() {
        return Collections.unmodifiableCollection(clans.values());
    }

    public Optional<Clan> get(UUID id) {
        return Optional.ofNullable(clans.get(id));
    }

    public Optional<Clan> of(UUID player) {
        return clans.values().stream().filter(c -> c.members.containsKey(player)).findFirst();
    }

    /** Par nom ou par tag, sans tenir compte des majuscules. */
    public Optional<Clan> find(String text) {
        return clans.values().stream().filter(c -> c.name().equalsIgnoreCase(text)).findFirst()
                .or(() -> clans.values().stream().filter(c -> c.tag().equalsIgnoreCase(text)).findFirst());
    }

    public static boolean validName(String name) {
        return name.matches("[A-Za-z0-9_-]{3,16}");
    }

    public static boolean validTag(String tag) {
        return tag.matches("[A-Za-z0-9]{2,4}");
    }

    /** Un nom ne peut pas non plus être le tag d'un autre clan : find() serait ambigu. */
    public boolean taken(String name, String tag) {
        return find(name).isPresent() || find(tag).isPresent();
    }

    public Clan create(UUID id, String name, String tag, UUID leader, String leaderName, long now) throws SQLException {
        if (taken(name, tag) || of(leader).isPresent()) throw new IllegalStateException("Création non vérifiée");
        Clan clan = new Clan(id, name, tag);
        Clan.Member first = new Clan.Member(leader, leaderName, Role.CHEF, now);
        store.create(clan, first);
        clan.members.put(leader, first);
        clans.put(id, clan);
        return clan;
    }

    public void dissolve(Clan clan) throws SQLException {
        store.delete(clan.id());
        clans.remove(clan.id());
        clans.values().forEach(c -> c.allies.remove(clan.id()));
    }

    public void join(Clan clan, UUID player, String name, long now) throws SQLException {
        if (of(player).isPresent()) throw new IllegalStateException("Déjà dans un clan");
        put(clan, new Clan.Member(player, name, Role.MEMBRE, now));
    }

    public void leave(Clan clan, UUID player) throws SQLException {
        store.remove(player);
        clan.members.remove(player);
    }

    public void setRole(Clan clan, Clan.Member member, Role role) throws SQLException {
        if (role == Role.CHEF || member.role() == Role.CHEF) throw new IllegalStateException("Passer par transfer");
        put(clan, member.with(role));
    }

    /** L'ancien chef devient officier. */
    public void transfer(Clan clan, Clan.Member next) throws SQLException {
        Clan.Member old = clan.members.values().stream().filter(m -> m.role() == Role.CHEF).findFirst().orElse(null);
        Clan.Member leader = next.with(Role.CHEF);
        if (old == null || old.id().equals(next.id())) {
            put(clan, leader);
            return;
        }
        Clan.Member former = old.with(Role.OFFICIER);
        store.save(clan.id(), former, leader);
        clan.members.put(former.id(), former);
        clan.members.put(leader.id(), leader);
    }

    public void ally(Clan a, Clan b, boolean allied) throws SQLException {
        store.ally(a.id(), b.id(), allied);
        if (allied) {
            a.allies.add(b.id());
            b.allies.add(a.id());
        } else {
            a.allies.remove(b.id());
            b.allies.remove(a.id());
        }
    }

    public void rename(UUID player, String name) throws SQLException {
        Clan clan = of(player).orElse(null);
        if (clan == null) return;
        Clan.Member member = clan.members.get(player);
        if (!member.name().equals(name)) put(clan, new Clan.Member(player, name, member.role(), member.joinedAt()));
    }

    /**
     * Les morts restent membres, pour retrouver leur clan s'ils sont ressuscités.
     * Sans aucun vivant, le clan est éteint (à l'appelant de le dissoudre). Si le chef
     * est mort, le vivant le plus gradé prend sa place.
     */
    public Fate settle(Clan clan, Predicate<UUID> alive) throws SQLException {
        if (clan.living(alive) == 0) return new Fate(clan, true, null);
        Clan.Member heir = clan.ranked().stream().filter(m -> alive.test(m.id())).findFirst().orElseThrow();
        if (heir.role() == Role.CHEF) return new Fate(clan, false, null);
        transfer(clan, heir);
        return new Fate(clan, false, clan.members.get(heir.id()));
    }

    /** Même clan ou clans alliés. */
    public boolean friends(UUID first, UUID second) {
        Clan a = of(first).orElse(null);
        Clan b = of(second).orElse(null);
        return a != null && b != null && (a == b || a.allies.contains(b.id()));
    }

    private void put(Clan clan, Clan.Member member) throws SQLException {
        store.save(clan.id(), member);
        clan.members.put(member.id(), member);
    }
}
