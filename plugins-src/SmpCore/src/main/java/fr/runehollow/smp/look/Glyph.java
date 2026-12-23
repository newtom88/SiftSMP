package fr.runehollow.smp.look;

/**
 * Icônes glissées dans le texte. Java et Bedrock lisent le même caractère dans leur pack.
 * Les codes sont lus par textures/fabrique.py : relance-le après un ajout.
 */
public enum Glyph {
    ARGENT('\uE200', "$"),
    AME('\uE201', "❖"),
    COEUR('\uE202', "❤"),
    EPEE('\uE203', "⚔"),
    CRANE('\uE204', "☠"),
    CLAN('\uE205', "⚑"),
    LUNE('\uE206', "☽"),
    LARGAGE('\uE207', "✈"),
    BOUCLIER('\uE208', "🛡"),
    PRIME('\uE209', "◎"),
    ECLAIR('\uE20A', "⚡"),
    CHANCE('\uE20B', "✚"),
    HUMAIN('\uE210', "☺"),
    CREEPER('\uE211', "✹"),
    ZOMBIE('\uE212', "☣"),
    ENDER('\uE213', "◉"),
    BLAZE('\uE214', "♨"),
    PHANTOM('\uE215', "✦"),
    ADMIN('\uE220', "♛"),
    MODERATEUR('\uE221', "⚒"),
    GUIDE('\uE222', "✎");

    private final char code;
    private final String fallback;

    Glyph(char code, String fallback) {
        this.code = code;
        this.fallback = fallback;
    }

    public char code() {
        return code;
    }

    /** Symbole de Minecraft, pour un joueur Java sans le pack. */
    public String fallback() {
        return fallback;
    }

    /** null si aucune icône ne porte ce nom. */
    public static Glyph find(String name) {
        for (Glyph glyph : values()) if (glyph.name().equalsIgnoreCase(name)) return glyph;
        return null;
    }
}
