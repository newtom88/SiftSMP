package fr.runehollow.smp.job;

import java.util.Locale;
import java.util.Optional;

/** Les quatre métiers progressent en même temps : rien à choisir, chacun avance selon ce qu'il fait. */
public enum Job {
    MINEUR("Mineur", "IRON_PICKAXE", "Miner et fondre des minerais"),
    FERMIER("Fermier", "WHEAT", "Récolter, élever, couper du bois, pêcher"),
    CHASSEUR("Chasseur", "BOW", "Tuer des monstres, cuire la viande"),
    ALCHIMISTE("Alchimiste", "BREWING_STAND", "Préparer des potions, enchanter");

    private final String label;
    private final String icon;
    private final String goal;

    Job(String label, String icon, String goal) {
        this.label = label;
        this.icon = icon;
        this.goal = goal;
    }

    public String label() {
        return label;
    }

    public String icon() {
        return icon;
    }

    public String goal() {
        return goal;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Job> parse(String text) {
        for (Job job : values()) if (job.name().equalsIgnoreCase(text)) return Optional.of(job);
        return Optional.empty();
    }
}
