package fr.runehollow.smp.economy;

import java.util.LinkedHashMap;
import java.time.ZoneId;
import java.time.LocalDate;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.StonecuttingRecipe;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Contenu de shop.yml, vérifié au chargement. Un prix à 0 signifie "indisponible". */
public final class Shop {

    /** "full" : prix d'achat sans promotion. */
    public record Offer(Material material, long buy, long sell, Rarity rarity, long full) {

        public boolean promo() {
            return buy < full;
        }
    }

    public record Category(String name, Material icon, List<Offer> offers) {
    }

    /** Les villageois en vendent sans limite : les racheter créerait de l'argent à l'infini. */
    private static final Set<Material> VILLAGER_GOODS = Set.of(Material.ENDER_PEARL, Material.EMERALD, Material.EMERALD_BLOCK);

    private static final ZoneId ZONE = ZoneId.of("Europe/Paris");

    private final List<Category> categories = new ArrayList<>();
    private final long day = today();

    /** Change à minuit, heure de Paris. */
    public static long today() {
        return LocalDate.now(ZONE).toEpochDay();
    }

    /** Faux quand les promotions de ce jour sont dépassées. */
    public boolean fresh() {
        return day == today();
    }

    public static Shop load(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), "shop.yml");
        if (!file.exists()) plugin.saveResource("shop.yml", false);
        ShopFile.update(plugin);
        Shop shop = new Shop();
        ConfigurationSection root = YamlConfiguration.loadConfiguration(file).getConfigurationSection("categories");
        if (root == null) {
            plugin.getLogger().warning("shop.yml vide ou illisible : boutique fermée.");
            return shop;
        }
        Map<String, Long> buys = new HashMap<>();
        Map<String, Double> sells = new HashMap<>();
        prices(plugin, root, buys, sells);
        List<Arbitrage.Craft> crafts = crafts(plugin);
        Set<String> exploits = Arbitrage.exploits(buys, sells, crafts);
        // Les promotions se calculent sur ce que la boutique rachète vraiment.
        sells.keySet().removeAll(exploits);
        VILLAGER_GOODS.forEach(material -> sells.remove(material.name()));
        Map<String, Long> deals = Deals.pick(shop.day, plugin.getConfig().getInt("boutique.promos"),
                plugin.getConfig().getInt("boutique.reduction"), buys, sells, crafts);
        for (String name : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(name);
            ConfigurationSection items = section == null ? null : section.getConfigurationSection("objets");
            if (items == null) continue;
            List<Offer> offers = new ArrayList<>();
            for (String key : items.getKeys(false)) {
                Material material = Material.matchMaterial(key);
                if (material == null || !material.isItem()) {
                    plugin.getLogger().warning("shop.yml : objet inconnu " + key);
                    continue;
                }
                long buy = price(items, key, "achat");
                long sell = price(items, key, "vente");
                if (exploits.contains(material.name())) {
                    plugin.getLogger().warning("shop.yml : vente de " + key
                            + " désactivée, on pourrait l'acheter ou la fabriquer moins cher que son prix de vente maximum.");
                    sell = 0;
                }
                if (sell > 0 && VILLAGER_GOODS.contains(material)) {
                    plugin.getLogger().info("shop.yml : vente de " + key + " désactivée, les villageois en vendent sans limite.");
                    sell = 0;
                }
                // Le même objet peut avoir un autre prix dans une autre catégorie : le plus bas l'emporte.
                long price = buy == 0 ? 0 : Math.min(buy, deals.getOrDefault(material.name(), buy));
                offers.add(new Offer(material, price, sell, rarity(plugin, items, key, sell), buy));
            }
            Material icon = Material.matchMaterial(section.getString("icone", "CHEST"));
            shop.categories.add(new Category(name, icon == null ? Material.CHEST : icon, List.copyOf(offers)));
        }
        return shop;
    }

    public List<Category> categories() {
        return categories;
    }

    /** Toutes les offres de cet objet, vide s'il n'est pas en boutique. */
    public List<Offer> find(Material material) {
        return categories.stream().flatMap(c -> c.offers().stream()).filter(o -> o.material() == material).toList();
    }

    /** Un menu resté ouvert peut montrer un prix d'hier. */
    public boolean current(Offer offer) {
        return find(offer.material()).stream().anyMatch(o -> o.buy() == offer.buy());
    }

    public List<Offer> promos() {
        Map<Material, Offer> found = new LinkedHashMap<>();
        for (Category category : categories) for (Offer offer : category.offers()) if (offer.promo()) found.putIfAbsent(offer.material(), offer);
        return List.copyOf(found.values());
    }

    private static Rarity rarity(JavaPlugin plugin, ConfigurationSection items, String key, long sell) {
        String name = items.getString(key + ".rarete", Rarity.guess(sell));
        if (!plugin.getConfig().isConfigurationSection("cours.raretes." + name)) {
            plugin.getLogger().warning("shop.yml : rareté inconnue " + name + " pour " + key);
            name = Rarity.guess(sell);
        }
        return Market.rarity(plugin, name);
    }

    private static long price(ConfigurationSection items, String key, String field) {
        return Math.clamp(items.getLong(key + "." + field, 0), 0, Money.MAX / 64);
    }

    private static void prices(JavaPlugin plugin, ConfigurationSection root, Map<String, Long> buy, Map<String, Double> sell) {
        for (String name : root.getKeys(false)) {
            ConfigurationSection items = root.getConfigurationSection(name + ".objets");
            if (items == null) continue;
            for (String key : items.getKeys(false)) {
                Material material = Material.matchMaterial(key);
                if (material == null) continue;
                long b = price(items, key, "achat");
                long s = price(items, key, "vente");
                // Un objet présent dans deux catégories : on retient le cas le plus exploitable.
                if (b > 0) buy.merge(material.name(), b, Math::min);
                // Au cours maximum : la boutique doit rester sûre même au meilleur prix de vente.
                if (s > 0) sell.merge(material.name(), s * rarity(plugin, items, key, s).max() / 1000.0, Math::max);
            }
        }
    }

    private static List<Arbitrage.Craft> crafts(JavaPlugin plugin) {
        List<Arbitrage.Craft> crafts = new ArrayList<>();
        for (Iterator<Recipe> it = plugin.getServer().recipeIterator(); it.hasNext(); ) {
            Recipe recipe = it.next();
            List<RecipeChoice> choices = new ArrayList<>();
            switch (recipe) {
                case ShapedRecipe shaped -> {
                    Map<Character, RecipeChoice> map = shaped.getChoiceMap();
                    for (String row : shaped.getShape()) {
                        for (char symbol : row.toCharArray()) {
                            if (map.get(symbol) != null) choices.add(map.get(symbol));
                        }
                    }
                }
                case ShapelessRecipe shapeless -> choices.addAll(shapeless.getChoiceList());
                case CookingRecipe<?> cooking -> choices.add(cooking.getInputChoice());
                case StonecuttingRecipe cutting -> choices.add(cutting.getInputChoice());
                default -> { }
            }
            ItemStack result = recipe.getResult();
            if (choices.isEmpty() || result.isEmpty()) continue;
            crafts.add(new Arbitrage.Craft(choices.stream().map(Shop::names).toList(),
                    result.getType().name(), result.getAmount()));
        }
        return crafts;
    }

    private static Set<String> names(RecipeChoice choice) {
        Set<String> names = new HashSet<>();
        if (choice instanceof RecipeChoice.MaterialChoice materials) {
            materials.getChoices().forEach(m -> names.add(m.name()));
        } else if (choice instanceof RecipeChoice.ExactChoice exact) {
            exact.getChoices().forEach(i -> names.add(i.getType().name()));
        }
        return names;
    }
}
