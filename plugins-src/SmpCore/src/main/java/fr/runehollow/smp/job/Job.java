package fr.runehollow.smp.job;

import java.util.Locale;
import java.util.Optional;

public enum Job {
    MINEUR("Mineur", "IRON_PICKAXE", "Miner des minerais naturels", "Chance de doubler ce que tu mines"),
    BUCHERON("Bûcheron", "IRON_AXE", "Couper des arbres", "Chance de doubler les bûches"),
    FERMIER("Fermier", "WHEAT", "Récolter des cultures mûres, élever des animaux", "Chance de doubler les récoltes"),
    CHASSEUR("Chasseur", "BOW", "Tuer des monstres (pas ceux des spawners)", "Chance d'avoir du butin en plus"),
    PECHEUR("Pêcheur", "FISHING_ROD", "Pêcher", "Chance d'attraper deux poissons"),
    FORGERON("Forgeron", "ANVIL", "Fabriquer de l'équipement, fondre, enchanter", "Enclume moins chère");

    private final String label;
    private final String icon;
    private final String goal;
    private final String perk;

    Job(String label, String icon, String goal, String perk) {
        this.label = label;
        this.icon = icon;
        this.goal = goal;
        this.perk = perk;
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

    public String perk() {
        return perk;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Job> parse(String text) {
        for (Job job : values()) if (job.name().equalsIgnoreCase(text)) return Optional.of(job);
        return Optional.empty();
    }
}
