package fr.runehollow.smp.beyond;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** Calendrier et tirages de la semaine, sans dépendance au serveur. */
final class Weekly {

    private Weekly() {
    }

    static long monday(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay();
    }

    /** Toujours le même tirage pour un joueur et une semaine : rien à enregistrer, rien à retirer au sort en trichant. */
    static List<String> draw(List<String> pool, UUID player, long week, int count) {
        List<String> shuffled = new ArrayList<>(pool);
        Collections.sort(shuffled);
        Collections.shuffle(shuffled, new Random(player.getMostSignificantBits() * 31 + player.getLeastSignificantBits() + week * 1_000_003));
        return List.copyOf(shuffled.subList(0, Math.min(count, shuffled.size())));
    }

    /** Le rendez-vous le plus récent, passé ou commencé à l'instant. */
    static ZonedDateTime last(ZonedDateTime now, DayOfWeek day, int hour) {
        ZonedDateTime at = now.with(TemporalAdjusters.previousOrSame(day)).toLocalDate().atTime(hour, 0).atZone(now.getZone());
        return at.isAfter(now) ? at.minusWeeks(1) : at;
    }

    static ZonedDateTime next(ZonedDateTime now, DayOfWeek day, int hour) {
        return last(now, day, hour).plusWeeks(1);
    }
}
