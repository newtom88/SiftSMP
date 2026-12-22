package fr.runehollow.smp.job;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Objets maison débloqués par les métiers. Le niveau requis est dans metiers/*.yml. */
public enum CustomItem {
    MARTEAU_FER("Marteau en fer", "IRON_PICKAXE", "Mine en 2 x 2, du côté visé. Accroupi : un seul bloc.",
            List.of("IBI", " S ", " S "), Map.of('I', "IRON_INGOT", 'B', "IRON_BLOCK", 'S', "STICK")),
    MARTEAU_DIAMANT("Marteau en diamant", "DIAMOND_PICKAXE", "Mine en 3 x 3. Accroupi : un seul bloc.",
            List.of("DBD", " S ", " S "), Map.of('D', "DIAMOND", 'B', "DIAMOND_BLOCK", 'S', "BLAZE_ROD")),
    MARTEAU_NETHERITE("Marteau en netherite", "NETHERITE_PICKAXE", "Mine en 5 x 5. Accroupi : un seul bloc.",
            List.of("NBN", " S ", " S "), Map.of('N', "NETHERITE_INGOT", 'B', "DIAMOND_BLOCK", 'S', "BLAZE_ROD")),
    PIOCHE_FOURNAISE("Pioche-fournaise", "DIAMOND_PICKAXE", "Fond le fer, l'or et le cuivre en minant.",
            List.of("DMD", " F ", " S "), Map.of('D', "DIAMOND", 'M', "MAGMA_BLOCK", 'F', "BLAST_FURNACE", 'S', "STICK")),
    GRANDE_HOUE("Grande houe", "IRON_HOE", "Récolte en 3 x 3 et replante.",
            List.of("IB", " S", " S"), Map.of('I', "IRON_INGOT", 'B', "IRON_BLOCK", 'S', "STICK")),
    HACHE_ABATTAGE("Hache d'abattage", "IRON_AXE", "Coupe l'arbre entier. Accroupi : une seule bûche.",
            List.of("IB", "IS", " S"), Map.of('I', "IRON_INGOT", 'B', "IRON_BLOCK", 'S', "STICK")),
    HACHE_GEANT("Hache du géant", "DIAMOND_AXE", "Coupe même les arbres géants. Accroupi : une seule bûche.",
            List.of("DB", "DS", " S"), Map.of('D', "DIAMOND", 'B', "DIAMOND_BLOCK", 'S', "BLAZE_ROD")),
    CANNE_MARIN("Canne du marin", "FISHING_ROD", "Ça mord 30 % plus vite.",
            List.of("  I", " IF", "I F"), Map.of('I', "IRON_INGOT", 'F', "STRING")),
    CANNE_ABYSSES("Canne des abysses", "FISHING_ROD", "Ça mord 55 % plus vite.",
            List.of("  D", " NF", "D F"), Map.of('D', "DIAMOND", 'N', "NAUTILUS_SHELL", 'F', "STRING")),
    KIT_REPARATION("Kit de réparation", "BRICK", "Clic droit : répare de 25 % l'armure portée.",
            List.of("ILI", "LIL", "ILI"), Map.of('I', "IRON_INGOT", 'L', "LEATHER")),
    KIT_MAITRE("Kit de maître", "NETHER_BRICK", "Clic droit : répare toute l'armure portée.",
            List.of("DLD", "LBL", "DLD"), Map.of('D', "DIAMOND", 'L', "LEATHER", 'B', "IRON_BLOCK")),
    FAUX_ROYALE("Faux royale", "DIAMOND_HOE", "Récolte en 5 x 5 et replante.",
            List.of("DB", " S", " S"), Map.of('D', "DIAMOND", 'B', "DIAMOND_BLOCK", 'S', "BLAZE_ROD")),
    LAME_CHASSEUR("Lame du chasseur", "IRON_SWORD", "+25 % de dégâts aux monstres.",
            List.of("I", "B", "S"), Map.of('I', "IRON_INGOT", 'B', "BONE_BLOCK", 'S', "STICK")),
    LAME_TRAQUEUR("Lame du traqueur", "DIAMOND_SWORD", "+40 % de dégâts aux monstres.",
            List.of("D", "D", "R"), Map.of('D', "DIAMOND_BLOCK", 'R', "BLAZE_ROD")),
    ELIXIR_VIE("Élixir de vie", "POTION", "Soigne 4 coeurs, puis régénère.",
            List.of("GPG", " B "), Map.of('G', "GHAST_TEAR", 'P', "GOLDEN_APPLE", 'B', "GLASS_BOTTLE")),
    ELIXIR_MINEUR("Élixir du mineur", "POTION", "Célérité II et vision nocturne, 8 min.",
            List.of("RCR", " B "), Map.of('R', "REDSTONE_BLOCK", 'C', "GOLDEN_CARROT", 'B', "GLASS_BOTTLE")),
    ELIXIR_OMBRE("Élixir d'ombre", "POTION", "Invisibilité et vitesse II, 3 min.",
            List.of("MFM", " B "), Map.of('M', "PHANTOM_MEMBRANE", 'F', "FERMENTED_SPIDER_EYE", 'B', "GLASS_BOTTLE"));

    private final String label;
    private final String base;
    private final String description;
    private final List<String> shape;
    private final Map<Character, String> ingredients;

    CustomItem(String label, String base, String description, List<String> shape, Map<Character, String> ingredients) {
        this.label = label;
        this.base = base;
        this.description = description;
        this.shape = shape;
        this.ingredients = ingredients;
    }

    public String label() {
        return label;
    }

    public String base() {
        return base;
    }

    public String description() {
        return description;
    }

    public List<String> shape() {
        return shape;
    }

    public Map<Character, String> ingredients() {
        return ingredients;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Côté du carré miné, 0 si ce n'est pas un marteau. */
    public int hammerSize() {
        return switch (this) {
            case MARTEAU_FER -> 2;
            case MARTEAU_DIAMANT -> 3;
            case MARTEAU_NETHERITE -> 5;
            default -> 0;
        };
    }

    public int harvestRadius() {
        return this == GRANDE_HOUE ? 1 : this == FAUX_ROYALE ? 2 : 0;
    }

    /** Nombre maximum de bûches coupées d'un coup, 0 si ce n'est pas une hache spéciale. */
    public int maxLogs() {
        return this == HACHE_ABATTAGE ? 48 : this == HACHE_GEANT ? 256 : 0;
    }

    /** Réduction de l'attente à la pêche, entre 0 et 1. */
    public double fishingSpeed() {
        return this == CANNE_MARIN ? 0.30 : this == CANNE_ABYSSES ? 0.55 : 0;
    }

    /** Part de la durabilité rendue à l'armure portée, entre 0 et 1. */
    public double repair() {
        return this == KIT_REPARATION ? 0.25 : this == KIT_MAITRE ? 1 : 0;
    }

    public double monsterBonus() {
        return this == LAME_CHASSEUR ? 0.25 : this == LAME_TRAQUEUR ? 0.4 : 0;
    }

    public static Optional<CustomItem> parse(String text) {
        for (CustomItem item : values()) if (item.name().equalsIgnoreCase(text)) return Optional.of(item);
        return Optional.empty();
    }
}
