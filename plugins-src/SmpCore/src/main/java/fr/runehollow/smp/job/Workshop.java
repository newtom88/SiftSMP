package fr.runehollow.smp.job;

import fr.runehollow.smp.look.Looks;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Crée et reconnaît les objets maison, et enregistre leurs recettes. */
public final class Workshop {

    private final JavaPlugin plugin;
    private final NamespacedKey key;

    public Workshop(JavaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "objet_metier");
    }

    public NamespacedKey recipe(CustomItem item) {
        return new NamespacedKey(plugin, item.key());
    }

    public void registerRecipes() {
        for (CustomItem item : CustomItem.values()) {
            ShapedRecipe recipe = new ShapedRecipe(recipe(item), create(item));
            recipe.shape(item.shape().toArray(String[]::new));
            item.ingredients().forEach((symbol, name) -> recipe.setIngredient(symbol, Material.valueOf(name)));
            plugin.getServer().addRecipe(recipe);
        }
    }

    public ItemStack create(CustomItem item) {
        ItemStack stack = Menu.icon(Material.valueOf(item.base()), null, item.description());
        ItemMeta meta = stack.getItemMeta();
        meta.itemName(Menu.line(item.label(), NamedTextColor.AQUA));
        meta.customName(Menu.line(item.label(), NamedTextColor.AQUA));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, item.name());
        Looks.apply(meta, item.key());
        if (meta instanceof PotionMeta potion) brew(item, potion);
        stack.setItemMeta(meta);
        return stack;
    }

    private static void brew(CustomItem item, PotionMeta potion) {
        switch (item) {
            case ELIXIR_VIE -> {
                potion.setColor(Color.fromRGB(0xE0405A));
                add(potion, PotionEffectType.INSTANT_HEALTH, 1, 1);
                add(potion, PotionEffectType.REGENERATION, 20 * 10, 0);
            }
            case ELIXIR_MINEUR -> {
                potion.setColor(Color.fromRGB(0xE8B23A));
                add(potion, PotionEffectType.HASTE, 20 * 480, 1);
                add(potion, PotionEffectType.NIGHT_VISION, 20 * 480, 0);
            }
            case ELIXIR_OMBRE -> {
                potion.setColor(Color.fromRGB(0x3B2A55));
                add(potion, PotionEffectType.INVISIBILITY, 20 * 180, 0);
                add(potion, PotionEffectType.SPEED, 20 * 180, 1);
            }
            default -> { }
        }
    }

    private static void add(PotionMeta potion, PotionEffectType type, int ticks, int level) {
        potion.addCustomEffect(new PotionEffect(type, ticks, level), true);
    }

    /** null pour un objet ordinaire. */
    public CustomItem identify(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta()) return null;
        String name = stack.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return name == null ? null : CustomItem.parse(name).orElse(null);
    }

    /** Nom utilisé dans metiers/*.yml. */
    public String name(ItemStack stack) {
        CustomItem item = identify(stack);
        return item == null ? stack.getType().name() : item.name();
    }
}
