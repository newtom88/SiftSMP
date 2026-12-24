package fr.runehollow.smp.race;

import java.util.Arrays;
import java.util.List;

/** Fin de l'arbre : deux maîtrises par race, une seule à la fois. L'ordre ne doit pas changer, il est enregistré. */
public enum Mastery {
    ERUDIT(Race.HUMAIN, "Érudit", "WRITABLE_BOOK", "XP de métier +10 % de plus"),
    VETERAN(Race.HUMAIN, "Vétéran", "IRON_SWORD", "Second souffle rend 5 coeurs au lieu de 3"),
    ARTIFICIER(Race.CREEPER, "Artificier", "TNT", "Tes explosions ralentissent leurs victimes 4 s"),
    BLINDAGE(Race.CREEPER, "Blindage", "NETHERITE_CHESTPLATE", "Armure +2, explosions subies 70 % moins fortes"),
    CONTAGION(Race.ZOMBIE, "Contagion", "ROTTEN_FLESH", "Tes coups ralentissent 2 s"),
    INCREVABLE(Race.ZOMBIE, "Increvable", "TOTEM_OF_UNDYING", "Sous 30 % de vie, dégâts subis -20 %"),
    REGARD(Race.ENDER, "Regard", "ENDER_EYE", "Ta téléportation va là où tu regardes"),
    INSAISISSABLE(Race.ENDER, "Insaisissable", "FEATHER", "Esquive un projectile sur cinq"),
    INFERNO(Race.BLAZE, "Inferno", "FIRE_CHARGE", "Tes coups enflamment 6 s au lieu de 3"),
    PHENIX(Race.BLAZE, "Phénix", "BLAZE_ROD", "Tuer un ennemi en feu te rend 2 coeurs"),
    RAPACE(Race.PHANTOM, "Rapace", "ELYTRA", "Dégâts +15 % quand tu planes"),
    NOCTURNE(Race.PHANTOM, "Nocturne", "BLACK_CANDLE", "La nuit : vision nocturne et dégâts +10 %");

    private final Race race;
    private final String label;
    private final String icon;
    private final String text;

    Mastery(Race race, String label, String icon, String text) {
        this.race = race;
        this.label = label;
        this.icon = icon;
        this.text = text;
    }

    public Race race() {
        return race;
    }

    public String label() {
        return label;
    }

    public String icon() {
        return icon;
    }

    public String text() {
        return text;
    }

    public static List<Mastery> of(Race race) {
        return Arrays.stream(values()).filter(m -> m.race == race).toList();
    }

    /** "choice" : 0 pour aucune, sinon 1 ou 2. */
    public static Mastery of(Race race, int choice) {
        List<Mastery> both = of(race);
        return choice < 1 || choice > both.size() ? null : both.get(choice - 1);
    }
}
