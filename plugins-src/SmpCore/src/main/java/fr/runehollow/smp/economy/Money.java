package fr.runehollow.smp.economy;

import java.util.Locale;
import java.util.OptionalLong;

/** Montants entiers uniquement : aucun arrondi, donc aucun centime créé par erreur. */
public final class Money {

    /** Plafond d'une seule opération. */
    public static final long MAX = 1_000_000_000L;

    private Money() {
    }

    /** "250", "1 500", "10k", "2m". Vide si invalide, nul, négatif ou trop grand. */
    public static OptionalLong parse(String text) {
        String clean = text.replace(" ", "").replace("_", "").toLowerCase(Locale.ROOT);
        long factor = 1;
        if (clean.endsWith("k")) factor = 1_000;
        else if (clean.endsWith("m")) factor = 1_000_000;
        if (factor > 1) clean = clean.substring(0, clean.length() - 1);
        if (!clean.matches("[0-9]{1,10}")) return OptionalLong.empty();
        long value = Long.parseLong(clean) * factor;
        return value < 1 || value > MAX ? OptionalLong.empty() : OptionalLong.of(value);
    }

    /** 1234567 -> "1 234 567 $" */
    public static String format(long amount, String symbol) {
        return String.format(Locale.ROOT, "%,d", amount).replace(',', ' ') + " " + symbol;
    }

    /** Prix unitaire en millièmes : 5200 -> "5,20 $", 5000 -> "5 $" */
    public static String formatUnit(long thousandths, String symbol) {
        if (thousandths % 1000 == 0) return format(thousandths / 1000, symbol);
        return String.format(Locale.ROOT, "%,d", thousandths / 1000).replace(',', ' ')
                + String.format(Locale.ROOT, ",%02d ", thousandths % 1000 / 10) + symbol;
    }

    /** Taxe arrondie au-dessus, sans jamais dépasser le prix. */
    public static long tax(long price, int percent) {
        long rate = Math.clamp(percent, 0, 100);
        return (price * rate + 99) / 100;
    }
}
