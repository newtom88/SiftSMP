package fr.runehollow.smp.job;

import java.util.ArrayList;
import java.util.List;

/**
 * Quêtes d'un joueur pour un jour, et son bonus d'assiduité en %.
 * Toutes les quêtes du jour faites : +1 %. Un jour manqué : bonus divisé par 2.
 */
public record DailyQuests(long day, int bonus, List<Entry> entries) {

    public record Entry(Job job, String quest, int progress, int goal) {
        public boolean done() {
            return progress >= goal;
        }
    }

    public DailyQuests {
        entries = List.copyOf(entries);
    }

    public boolean complete() {
        return !entries.isEmpty() && entries.stream().allMatch(Entry::done);
    }

    /** Bonus restant au matin de "today", avant de tirer de nouvelles quêtes. */
    public int bonusOn(long today) {
        // Le jour enregistré compte comme manqué s'il n'est pas terminé, ainsi que chaque jour sans connexion.
        long missed = Math.max(0, today - day - 1) + (complete() || today <= day ? 0 : 1);
        return missed > 30 ? 0 : bonus >> missed;
    }

    /** Avance la quête à cette place. Le bonus augmente quand la dernière se termine. */
    public DailyQuests advance(int slot, int amount, int maxBonus) {
        Entry old = entries.get(slot);
        if (old.done() || amount <= 0) return this;
        List<Entry> next = new ArrayList<>(entries);
        next.set(slot, new Entry(old.job(), old.quest(), (int) Math.min(old.goal(), (long) old.progress() + amount), old.goal()));
        DailyQuests result = new DailyQuests(day, bonus, next);
        return result.complete() ? new DailyQuests(day, Math.max(bonus, Math.min(maxBonus, bonus + 1)), next) : result;
    }
}
