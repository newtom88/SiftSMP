package fr.runehollow.smp.spirit;

/** Passifs achetés avec des âmes, en trois niveaux. Gardés après la mort. */
public enum Passive {
    VITALITE("Vitalité", "GOLDEN_APPLE", "+%d coeur(s)"),
    PLUME("Plume", "FEATHER", "chute sans dégâts +%d bloc(s)"),
    CELERITE("Célérité", "SUGAR", "vitesse +%d %%"),
    TENACITE("Ténacité", "SHIELD", "armure +%d"),
    MOISSON("Moisson", "SOUL_LANTERN", "âmes gagnées +%d %%"),
    FUREUR("Fureur", "NETHERITE_SWORD", "dégâts +%d %%"),
    CANALISATION("Canalisation", "CLOCK", "recharge des sorts -%d %%");

    public static final int MAX = 3;
    /** Prix des niveaux 1, 2 et 3. */
    private static final int[] PRICES = {200, 450, 900};

    private final String label;
    private final String icon;
    private final String text;

    Passive(String label, String icon, String text) {
        this.label = label;
        this.icon = icon;
        this.text = text;
    }

    public String label() {
        return label;
    }

    public String icon() {
        return icon;
    }

    /** Valeur affichée pour ce niveau. */
    public int value(int level) {
        return level * switch (this) {
            case VITALITE, TENACITE, PLUME -> 1;
            case CELERITE, FUREUR -> 2;
            case CANALISATION -> 8;
            case MOISSON -> 10;
        };
    }

    public String describe(int level) {
        return text.formatted(value(level));
    }

    /** Prix pour passer de "level" au suivant. */
    public static int price(int level) {
        return PRICES[level];
    }
}
