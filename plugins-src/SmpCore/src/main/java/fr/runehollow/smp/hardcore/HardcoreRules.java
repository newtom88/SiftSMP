package fr.runehollow.smp.hardcore;

/** Équilibrage du hardcore, sans aucune dépendance à Minecraft. */
public record HardcoreRules(int baseHealth, int healthLoss, int minHealth, int maxCost) {

    public HardcoreRules {
        baseHealth = Math.max(1, baseHealth);
        healthLoss = Math.max(0, healthLoss);
        minHealth = Math.clamp(minHealth, 1, baseHealth);
        maxCost = Math.max(1, maxCost);
    }

    /** Nombre de totems pour ramener quelqu'un déjà ressuscité "revivals" fois. */
    public int cost(int revivals) {
        return Math.min(maxCost, revivals + 1);
    }

    public int maxHealth(int revivals) {
        return maxHealth(revivals, 0);
    }

    /** "bonus" vient de la race ; il peut être négatif. */
    public int maxHealth(int revivals, int bonus) {
        return (int) Math.max(minHealth, baseHealth + bonus - (long) healthLoss * revivals);
    }

    /** 13 demi-coeurs -> "6.5" */
    public static String hearts(int health) {
        return health % 2 == 0 ? String.valueOf(health / 2) : (health / 2) + ".5";
    }
}
