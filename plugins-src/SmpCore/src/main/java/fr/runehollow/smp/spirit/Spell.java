package fr.runehollow.smp.spirit;

/** Sorts lancés avec le Focus d'âme. */
public enum Spell {
    SOIN("Soin", "GLISTERING_MELON_SLICE", 150, 80, 40, "Rend 3 coeurs"),
    BOND("Bond", "RABBIT_FOOT", 150, 40, 10, "Te propulse vers l'avant, sans dégâts de chute"),
    ONDE("Onde de choc", "HEART_OF_THE_SEA", 300, 100, 25, "Blesse et repousse tout ce qui t'entoure"),
    BOUCLIER("Bouclier", "TURTLE_SCUTE", 300, 120, 60, "4 coeurs d'absorption pendant 10 secondes");

    private final String label;
    private final String icon;
    private final int price;
    private final int cost;
    private final int cooldown;
    private final String text;

    Spell(String label, String icon, int price, int cost, int cooldown, String text) {
        this.label = label;
        this.icon = icon;
        this.price = price;
        this.cost = cost;
        this.cooldown = cooldown;
        this.text = text;
    }

    public String label() {
        return label;
    }

    public String icon() {
        return icon;
    }

    /** Âmes pour l'apprendre, une seule fois. */
    public int price() {
        return price;
    }

    /** Âmes par lancer. */
    public int cost() {
        return cost;
    }

    /** Secondes entre deux lancers. */
    public int cooldown() {
        return cooldown;
    }

    public String text() {
        return text;
    }
}
