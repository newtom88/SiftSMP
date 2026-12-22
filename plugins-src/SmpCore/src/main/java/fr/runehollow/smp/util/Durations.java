package fr.runehollow.smp.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Durées tapées par un joueur : 30m, 2h, 3j, ou un mélange comme 1j12h. */
public final class Durations {

    private static final Pattern PART = Pattern.compile("(\\d{1,4})([jhm])");

    private Durations() {
    }

    /** En millisecondes, ou -1 si le texte est invalide. */
    public static long parse(String text) {
        Matcher part = PART.matcher(text.toLowerCase());
        long total = 0;
        int end = 0;
        while (part.find() && part.start() == end) {
            end = part.end();
            total += Long.parseLong(part.group(1)) * switch (part.group(2)) {
                case "j" -> 86_400_000L;
                case "h" -> 3_600_000L;
                default -> 60_000L;
            };
        }
        return end == text.length() && total > 0 ? total : -1;
    }
}
