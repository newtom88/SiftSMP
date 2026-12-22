package fr.runehollow.smp.economy;

/**
 * Limites d'évolution d'un prix de vente. Le cours est en millièmes : 1000 = prix de shop.yml.
 * "volume" est le nombre d'objets vendus par heure pour lequel le cours ne bouge pas.
 */
public record Rarity(String name, int min, int max, int volume) {

    /** Cours normal. */
    public static final int NORMAL = 1000;

    public Rarity {
        min = Math.clamp(min, 1, NORMAL);
        max = Math.clamp(max, NORMAL, 100 * NORMAL);
        volume = Math.max(1, volume);
    }

    /** Quand shop.yml ne précise pas la rareté, elle est déduite du prix de vente. */
    public static String guess(long sell) {
        if (sell < 5) return "commun";
        if (sell < 20) return "peu-commun";
        return sell < 100 ? "rare" : "epique";
    }

    public int clamp(int rate) {
        return Math.clamp(rate, min, max);
    }

    /**
     * Cours de l'heure suivante. Rien de vendu : hausse maximale. Volume normal : stable.
     * Double du volume ou plus : baisse maximale.
     */
    public int next(int rate, long sold, int risePercent, int dropPercent) {
        double gap = 1 - (double) sold / volume;
        double percent = gap >= 0 ? gap * Math.clamp(risePercent, 0, 100)
                : Math.max(-1, gap) * Math.clamp(dropPercent, 0, 90);
        return clamp((int) Math.round(clamp(rate) * (1 + percent / 100)));
    }

    /** Combien d'objets vendre sans dépasser "money". */
    public static int affordable(long price, int rate, long money, int wanted) {
        if (money <= 0 || price <= 0 || rate <= 0) return 0;
        return (int) Math.min(wanted, money * 1000 / (price * rate));
    }

    /** Total d'une vente, arrondi en dessous : vendre en plusieurs fois ne rapporte jamais plus. */
    public static long total(long basePrice, int rate, long amount) {
        return basePrice * rate * amount / NORMAL;
    }
}
