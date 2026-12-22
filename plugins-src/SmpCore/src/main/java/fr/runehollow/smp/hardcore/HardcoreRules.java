package fr.runehollow.smp.hardcore;

/** Équilibrage du hardcore, sans aucune dépendance à Minecraft. */
public record HardcoreRules(int baseHealth, int maxCost) {

    public HardcoreRules {
        baseHealth = Math.max(2, baseHealth);
        maxCost = Math.max(1, maxCost);
    }

    /** Nombre de totems pour ramener quelqu'un déjà ressuscité "revivals" fois. */
    public int cost(int revivals) {
        return Math.min(maxCost, revivals + 1);
    }

    /** Demi-coeurs maximum. "bonus" vient de la race ; il peut être négatif. */
    public int maxHealth(int bonus) {
        return Math.max(2, baseHealth + bonus);
    }
}
