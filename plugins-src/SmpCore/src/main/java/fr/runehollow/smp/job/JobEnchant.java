package fr.runehollow.smp.job;

import java.util.List;
import java.util.Locale;

/** Enchantements maison, deux par métier. Trois niveaux chacun. */
public enum JobEnchant {
    FILON("Filon", Job.MINEUR, "Casse le filon entier : %d minerais max. Accroupi : un seul.", 8, 16, 32),
    AIMANT("Aimant", Job.MINEUR, "%d %% de chance que le butin aille droit dans l'inventaire.", 50, 75, 100),
    REBOISEMENT("Reboisement", Job.BUCHERON, "%d %% de chance de replanter une pousse de ton inventaire.", 50, 75, 100),
    ABATTAGE("Abattage", Job.BUCHERON, "Coupe l'arbre entier : %d bûches max. Accroupi : une seule.", 32, 96, 256),
    ABONDANCE("Abondance", Job.FERMIER, "%d %% de chance d'une récolte en plus.", 10, 20, 30),
    SEMEUR("Semeur", Job.FERMIER, "%d %% de chance de replanter tout seul, avec tes graines.", 50, 75, 100),
    TROPHEE("Trophée", Job.CHASSEUR, "%d %% de chance de garder la tête du monstre.", 1, 2, 4),
    SANGSUE("Sangsue", Job.CHASSEUR, "Tuer un monstre soigne %d demi-coeur(s).", 1, 2, 3),
    DOUBLE_PRISE("Double prise", Job.PECHEUR, "%d %% de chance de pêcher un deuxième poisson.", 10, 20, 30),
    TRESOR("Trésor englouti", Job.PECHEUR, "%d %% de chance de remonter un trésor en plus.", 2, 4, 6),
    TREMPE("Trempe", Job.FORGERON, "%d %% de chance que l'armure ne s'use pas.", 15, 30, 45),
    REGENERATION("Métal vivant", Job.FORGERON, "L'armure portée regagne %d point(s) de durabilité toutes les 10 s.", 1, 2, 3);

    public static final int MAX = 3;

    private final String label;
    private final Job job;
    private final String text;
    private final int[] values;

    JobEnchant(String label, Job job, String text, int... values) {
        this.label = label;
        this.job = job;
        this.text = text;
        this.values = values;
    }

    public String label() {
        return label;
    }

    public Job job() {
        return job;
    }

    public String key() {
        return "ench_" + name().toLowerCase(Locale.ROOT);
    }

    /** Effet au niveau donné, 0 sans enchantement. */
    public int value(int level) {
        return level < 1 ? 0 : values[Math.min(level, MAX) - 1];
    }

    public String describe(int level) {
        return String.format(Locale.ROOT, text, value(level));
    }

    public static String roman(int level) {
        return "I".repeat(Math.clamp(level, 0, MAX));
    }

    /** Peut-on le poser sur cet objet ? Nom Minecraft, par exemple DIAMOND_PICKAXE. */
    public boolean fits(String material) {
        return switch (job) {
            case MINEUR -> material.endsWith("_PICKAXE");
            case BUCHERON -> material.endsWith("_AXE");
            case FERMIER -> material.endsWith("_HOE");
            case CHASSEUR -> material.endsWith("_SWORD");
            case PECHEUR -> material.equals("FISHING_ROD");
            case FORGERON -> List.of("_HELMET", "_CHESTPLATE", "_LEGGINGS", "_BOOTS").stream().anyMatch(material::endsWith);
        };
    }

    public String support() {
        return switch (job) {
            case MINEUR -> "Pioches";
            case BUCHERON -> "Haches";
            case FERMIER -> "Houes";
            case CHASSEUR -> "Épées";
            case PECHEUR -> "Cannes à pêche";
            case FORGERON -> "Armures";
        };
    }
}
