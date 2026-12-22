package fr.runehollow.smp.quest;

import fr.runehollow.smp.quest.QuestConfig.Chapter;
import fr.runehollow.smp.quest.QuestConfig.Quest;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Avancement de tous les joueurs et clans, en mémoire, écrit par lots avec flush(). */
public final class QuestBook {

    private record Key(UUID player, String quest) {
    }

    private final QuestStore store;
    private final Map<UUID, Map<String, QuestStore.Row>> rows;
    private final Map<UUID, QuestStore.Week> weeks;
    private final Set<Key> dirty = new HashSet<>();
    private final Set<UUID> dirtyWeeks = new HashSet<>();

    public QuestBook(QuestStore store) throws SQLException {
        this.store = store;
        this.rows = store.progress();
        this.weeks = store.weeks();
    }

    private QuestStore.Row row(UUID player, String quest) {
        QuestStore.Row row = rows.getOrDefault(player, Map.of()).get(quest);
        return row != null ? row : new QuestStore.Row(player, quest, 0, false);
    }

    public int progress(UUID player, Quest quest) {
        QuestStore.Row row = row(player, quest.id());
        return row.done() ? quest.goal() : Math.min(quest.goal(), row.progress());
    }

    public boolean done(UUID player, Quest quest) {
        return row(player, quest.id()).done();
    }

    public boolean finished(UUID player, Chapter chapter) {
        return chapter.quests().stream().allMatch(q -> done(player, q));
    }

    public boolean unlocked(UUID player, QuestConfig config, Chapter chapter) {
        Chapter before = config.chapters().get(chapter.after());
        return before == null || finished(player, before);
    }

    /** Quête en cours d'un chapitre, ou null s'il est verrouillé ou terminé. */
    public Quest current(UUID player, QuestConfig config, Chapter chapter) {
        if (!unlocked(player, config, chapter)) return null;
        return chapter.quests().stream().filter(q -> !done(player, q)).findFirst().orElse(null);
    }

    /** Les quêtes en cours, une par chapitre ouvert. */
    public List<Quest> active(UUID player, QuestConfig config) {
        List<Quest> active = new ArrayList<>();
        for (Chapter chapter : config.chapters().values()) {
            Quest quest = current(player, config, chapter);
            if (quest != null) active.add(quest);
        }
        return active;
    }

    /** Fixe l'avancement. Retourne true si la quête vient de se terminer, et une seule fois. */
    public boolean set(UUID player, Quest quest, int value) {
        QuestStore.Row old = row(player, quest.id());
        int progress = Math.clamp(value, 0, quest.goal());
        if (old.done() || progress == old.progress() && progress < quest.goal()) return false;
        boolean done = progress >= quest.goal();
        rows.computeIfAbsent(player, id -> new HashMap<>())
                .put(quest.id(), new QuestStore.Row(player, quest.id(), progress, done));
        dirty.add(new Key(player, quest.id()));
        return done;
    }

    public boolean add(UUID player, Quest quest, int amount) {
        return set(player, quest, (int) Math.min(Integer.MAX_VALUE, (long) progress(player, quest) + Math.max(0, amount)));
    }

    public QuestStore.Week week(UUID clan) {
        return weeks.get(clan);
    }

    public void setWeek(UUID clan, QuestStore.Week week) {
        weeks.put(clan, week);
        dirtyWeeks.add(clan);
    }

    public void forgetClan(UUID clan) throws SQLException {
        weeks.remove(clan);
        dirtyWeeks.remove(clan);
        store.forgetClan(clan);
    }

    public void flush() throws SQLException {
        if (dirty.isEmpty() && dirtyWeeks.isEmpty()) return;
        List<QuestStore.Row> changed = new ArrayList<>();
        for (Key key : dirty) changed.add(row(key.player(), key.quest()));
        Map<UUID, QuestStore.Week> changedWeeks = new HashMap<>();
        for (UUID clan : dirtyWeeks) changedWeeks.put(clan, weeks.get(clan));
        store.save(changed, changedWeeks);
        dirty.clear();
        dirtyWeeks.clear();
    }
}
