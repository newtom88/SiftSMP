package fr.runehollow.smp.race;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Les races et leur description. Les effets sont dans RacePassives et RacePowers. */
public enum Race {
    HUMAIN("Humain", "PLAYER_HEAD", 0, "",
            List.of("+10 % d'XP dans les métiers"),
            List.of()),
    CREEPER("Creeper", "CREEPER_HEAD", 0, "Explosion, sans dégâts pour toi",
            List.of(),
            List.of("Affaibli près des chats", "Attaqué par les golems de fer")),
    ZOMBIE("Zombie", "ZOMBIE_HEAD", 0, "",
            List.of("Frappe plus fort la nuit"),
            List.of("Attaqué par les golems de fer", "Les villageois te fuient et refusent d'échanger",
                    "Commence dans une grotte")),
    ENDER("Ender", "ENDER_PEARL", 0, "Téléportation au hasard, à 8 blocs max",
            List.of(),
            List.of("L'eau et la pluie te blessent", "Commence dans une dimension au hasard",
                    "Hors Overworld : /rtp Overworld bloqué tant que tu n'y es pas revenu")),
    BLAZE("Blaze", "BLAZE_POWDER", 0, "Boule de feu",
            List.of("Immunisé au feu et à la lave"),
            List.of("L'eau et la pluie te blessent",
                    "Commence dans le Nether, /rtp Overworld bloqué tant que tu n'y es pas allé")),
    PHANTOM("Phantom", "PHANTOM_MEMBRANE", -6, "",
            List.of("Ailes permanentes"),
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
