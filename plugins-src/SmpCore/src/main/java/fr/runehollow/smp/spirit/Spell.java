package fr.runehollow.smp.spirit;

import fr.runehollow.smp.race.Race;

/** Sorts lancés avec le Focus d'âme, en trois niveaux. Certains n'appartiennent qu'à une race. */
public enum Spell {
    SOIN("Soin", "GLISTERING_MELON_SLICE", null, 150, 80, 40, "Rend 3 coeurs", "Rend 4 coeurs", "Rend 5 coeurs"),
    BOND("Bond", "RABBIT_FOOT", null, 150, 40, 10, "Te propulse vers l'avant, sans dégâts de chute", "Un élan plus long", "Un très long élan"),
    ONDE("Onde de choc", "HEART_OF_THE_SEA", null, 300, 100, 25, "3 coeurs de dégâts autour de toi, et du recul", "4 coeurs de dégâts", "5 coeurs de dégâts"),
    BOUCLIER("Bouclier", "TURTLE_SCUTE", null, 300, 120, 60, "4 coeurs d'absorption, 10 s", "6 coeurs d'absorption", "8 coeurs d'absorption"),
    GIVRE("Givre", "BLUE_ICE", null, 250, 90, 25, "Ralentit fortement autour de toi, 3 s", "Ralentit 4 s", "Ralentit 5 s"),
    OMBRE("Ombre", "ENDER_EYE", null, 300, 110, 45, "Invisible 4 s, mais pas ton armure", "Invisible 6 s", "Invisible 8 s"),
    EVEIL("Éveil", "NETHER_STAR", null, 330, 400, 300, "Force et vitesse 8 s, autres sorts à moitié prix", "Pendant 10 s", "Pendant 12 s"),
    RALLIEMENT("Ralliement", "GOAT_HORN", Race.HUMAIN, 350, 150, 60, "Soigne et protège ton clan autour de toi, 5 s", "Pendant 7 s", "Pendant 9 s"),
    MINE("Mine d'âme", "TNT", Race.CREEPER, 350, 130, 20, "Explosion retardée là où tu regardes", "Explosion plus forte", "Explosion bien plus forte"),
    MORSURE("Morsure", "ROTTEN_FLESH", Race.ZOMBIE, 350, 110, 15, "2,5 coeurs de dégâts, dont la moitié te soigne", "3,5 coeurs de dégâts", "4,5 coeurs de dégâts"),
    ECHANGE("Échange", "ENDER_PEARL", Race.ENDER, 350, 120, 25, "Échange ta place avec ta cible, à 12 blocs", "À 16 blocs", "À 20 blocs"),
    BRASIER("Brasier", "BLAZE_POWDER", Race.BLAZE, 350, 120, 25, "Brûle tout autour de toi, 4 s", "Plus de dégâts, 5 s", "Encore plus de dégâts, 6 s"),
    HURLEMENT("Hurlement", "PHANTOM_MEMBRANE", Race.PHANTOM, 350, 120, 30, "Aveugle et affaiblit autour de toi, 3 s", "Pendant 4 s", "Pendant 5 s");

    public static final int MAX = 3;
    /** Éclats du Vide en plus des âmes pour le dernier niveau : il se gagne après le dragon. */
    public static final int SHARDS = 3;

    private final String label;
    private final String icon;
    private final Race race;
    private final int price;
    private final int cost;
    private final int cooldown;
    private final String[] texts;

    Spell(String label, String icon, Race race, int price, int cost, int cooldown, String... texts) {
        this.label = label;
        this.icon = icon;
        this.race = race;
        this.price = price;
        this.cost = cost;
        this.cooldown = cooldown;
        this.texts = texts;
    }

    public String label() {
        return label;
    }

    public String icon() {
        return icon;
    }

    /** Race qui peut le lancer, null pour toutes. */
    public Race race() {
        return race;
    }

    public boolean usable(Race by) {
        return race == null || race == by;
    }

    /** Âmes pour passer de "level" au niveau suivant. 0 : pas encore appris. */
    public int price(int level) {
        return Math.min(Spirit.MAX, price * (level + 1));
    }

    /** Éclats du Vide demandés en plus pour ce même passage. */
    public int shards(int level) {
        return level == MAX - 1 ? SHARDS : 0;
    }

    /** Âmes par lancer, avant le passif Économie et l'Éveil. */
    public int cost() {
        return cost;
    }

    /** Secondes entre deux lancers, avant le passif Canalisation. */
    public int cooldown() {
        return cooldown;
    }

    /** Durée de l'Éveil, en secondes. */
    public static int awakening(int level) {
        return 6 + 2 * level;
    }

    public String text(int level) {
        return texts[Math.clamp(level, 1, MAX) - 1];
    }
}
