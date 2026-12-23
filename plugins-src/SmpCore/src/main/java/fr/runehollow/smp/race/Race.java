package fr.runehollow.smp.race;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Les races et leur description. Les effets sont dans RacePassives et RacePowers. */
public enum Race {
    HUMAIN("Humain", "PLAYER_HEAD", 0, "Second souffle, 3 coeurs rendus et poisons effacés",
            List.of("+10 % d'XP dans les métiers", "Faim 30 % plus lente"),
            List.of()),
    CREEPER("Creeper", "CREEPER_HEAD", 0, "Explosion, sans dégâts pour toi",
            List.of("Les creepers t'ignorent", "Explosions 40 % moins fortes sur toi"),
            List.of("Affaibli près des chats", "Attaqué par les golems de fer")),
    ZOMBIE("Zombie", "ZOMBIE_HEAD", 0, "Frénésie, tes coups te soignent pendant 6 s",
            List.of("Frappe plus fort la nuit", "Les zombies t'ignorent", "La chair pourrie te nourrit bien"),
            List.of("Attaqué par les golems de fer", "Les villageois te fuient et refusent d'échanger",
                    "Commence dans une grotte")),
    ENDER("Ender", "ENDER_PEARL", 0, "Téléportation au hasard, à 8 blocs max",
            List.of("Les endermen t'ignorent", "Tes perles ne te blessent pas"),
            List.of("L'eau et la pluie te blessent", "Commence dans une dimension au hasard",
                    "Hors Overworld : /rtp Overworld bloqué tant que tu n'y es pas revenu")),
    BLAZE("Blaze", "BLAZE_POWDER", 0, "Boule de feu",
            List.of("Immunisé au feu et à la lave", "Tes coups enflamment 3 s", "Les blazes t'ignorent"),
            List.of("L'eau et la pluie te blessent",
                    "Commence dans le Nether, /rtp Overworld bloqué tant que tu n'y es pas allé")),
    PHANTOM("Phantom", "PHANTOM_MEMBRANE", -6, "Rafale, un élan qui sert aussi à décoller",
            List.of("Ailes permanentes", "Les phantoms t'ignorent", "Percuter un mur fait moitié moins mal"),
            List.of("7 coeurs", "Pas de plastron : les ailes prennent la place", "Affaibli le jour",
                    "Ralenti par la peur près des creepers"));

    private final String label;
    private final String icon;
    private final int healthBonus;
    private final String power;
    private final List<String> strengths;
    private final List<String> weaknesses;

    Race(String label, String icon, int healthBonus, String power, List<String> strengths, List<String> weaknesses) {
        this.label = label;
        this.icon = icon;
        this.healthBonus = healthBonus;
        this.power = power;
        this.strengths = strengths;
        this.weaknesses = weaknesses;
    }

    public String label() {
        return label;
    }

    public String icon() {
        return icon;
    }

    /** Demi-coeurs ajoutés à la vie maximum. */
    public int healthBonus() {
        return healthBonus;
    }

    /** Description du pouvoir actif, vide s'il n'y en a pas. */
    public String power() {
        return power;
    }

    public List<String> strengths() {
        return strengths;
    }

    public List<String> weaknesses() {
        return weaknesses;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Race> parse(String text) {
        for (Race race : values()) {
            if (race.name().equalsIgnoreCase(text)) return Optional.of(race);
        }
        return Optional.empty();
    }

    /** Monstres qui n'attaquent pas cette race, sauf si elle les frappe d'abord. */
    public boolean kin(String monster) {
        return switch (this) {
            case HUMAIN -> false;
            case CREEPER -> monster.equals("CREEPER");
            case ZOMBIE -> List.of("ZOMBIE", "HUSK", "DROWNED", "ZOMBIE_VILLAGER").contains(monster);
            case ENDER -> monster.equals("ENDERMAN");
            case BLAZE -> monster.equals("BLAZE");
            case PHANTOM -> monster.equals("PHANTOM");
        };
    }

    /** Races blessées par l'eau et la pluie. */
    public boolean hatesWater() {
        return this == ENDER || this == BLAZE;
    }

    /** Heure du monde (0 à 23999) : nuit au sens des monstres. */
    public static boolean isNight(long time) {
        return time >= 13_000 && time < 23_000;
    }

    /** Une faiblesse blesse, mais ne tue jamais seule : il reste toujours un coeur. */
    public static double harmless(double damage, double health) {
        return Math.max(0, Math.min(damage, health - 2));
    }
}
