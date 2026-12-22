package fr.runehollow.smp.economy;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Cherche les objets qu'on pourrait acheter, fabriquer, puis revendre avec profit, à l'infini. */
public final class Arbitrage {

    /** Chaque ingrédient est la liste des objets acceptés dans cette case. */
    public record Craft(List<Set<String>> ingredients, String result, int amount) {
    }

    private Arbitrage() {
    }

    public static Set<String> exploits(Map<String, Long> buy, Map<String, Double> sell, Collection<Craft> crafts) {
        // Coût minimal de chaque objet, en enchaînant les recettes jusqu'à ce que plus rien ne baisse.
        Map<String, Double> cost = new HashMap<>();
        buy.forEach((item, price) -> cost.put(item, price.doubleValue()));
        boolean changed = true;
        for (int round = 0; changed && round < 20; round++) {
            changed = false;
            for (Craft craft : crafts) {
                double total = 0;
                for (Set<String> choices : craft.ingredients()) {
                    total += choices.stream().mapToDouble(c -> cost.getOrDefault(c, Double.POSITIVE_INFINITY))
                            .min().orElse(Double.POSITIVE_INFINITY);
                }
                double unit = total / craft.amount();
                if (unit < cost.getOrDefault(craft.result(), Double.POSITIVE_INFINITY) - 1e-9) {
                    cost.put(craft.result(), unit);
                    changed = true;
                }
            }
        }
        Set<String> found = new TreeSet<>();
        sell.forEach((item, price) -> {
            if (price > cost.getOrDefault(item, Double.POSITIVE_INFINITY)) found.add(item);
        });
        return found;
    }
}
