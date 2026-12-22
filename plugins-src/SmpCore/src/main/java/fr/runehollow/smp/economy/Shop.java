package fr.runehollow.smp.economy;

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

    public record Offer(Material material, long buy, long sell, Rarity rarity) {
    }

    public record Category(String name, Material icon, List<Offer> offers) {
    }

    /** Les villageois en vendent sans limite : les racheter créerait de l'argent à l'infini. */
    private static final Set<Material> VILLAGER_GOODS = Set.of(Material.ENDER_PEARL, Material.EMERALD, Material.EMERALD_BLOCK);

    private final List<Category> categories = new ArrayList<>();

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
        Set<String> exploits = exploits(plugin, root);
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
                offers.add(new Offer(material, buy, sell, rarity(plugin, items, key, sell)));
            }
            Material icon = Material.matchMaterial(section.getString("icone", "CHEST"));
            shop.categories.add(new Category(name, icon == null ? Material.CHEST : icon, List.copyOf(offers)));
        }
        return shop;
    }

    public List<Category> categories() {
        return categories;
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

    private static Set<String> exploits(JavaPlugin plugin, ConfigurationSection root) {
        Map<String, Long> buy = new HashMap<>();
        Map<String, Double> sell = new HashMap<>();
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
        return Arbitrage.exploits(buy, sell, crafts(plugin));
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
