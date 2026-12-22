package fr.runehollow.smp.hardcore;

import fr.runehollow.smp.look.Looks;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Le Totem d'âme. Base : clé d'épreuve maudite, un objet vanilla visible sur Java
 * et Bedrock, sans recette ni usage au clic hors des coffres-forts.
 */
public final class SoulTotem {

    /** Nom de sa texture. */
    public static final String TEXTURE = "totem_ame";

    private final JavaPlugin plugin;
    private final NamespacedKey key;

    public SoulTotem(JavaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "totem_ame");
    }

    public NamespacedKey key() {
        return key;
    }

    public ItemStack create(int amount) {
        ItemStack item = new ItemStack(Material.OMINOUS_TRIAL_KEY, amount);
        ItemMeta meta = item.getItemMeta();
        meta.itemName(Component.text("Totem d'âme", NamedTextColor.LIGHT_PURPLE));
        meta.lore(List.of(
                line("Ramène un joueur d'entre les morts."),
                line("Clic droit pour choisir une âme.")));
        meta.setEnchantmentGlintOverride(true);
        Looks.apply(meta, TEXTURE);
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text) {
        return Component.text(text, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false);
    }

    public boolean is(ItemStack item) {
        return item != null && item.getType() == Material.OMINOUS_TRIAL_KEY && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    public int count(Player player) {
        int total = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (is(item)) total += item.getAmount();
        }
        return total;
    }

    public void take(Player player, int amount) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length && amount > 0; slot++) {
            ItemStack item = contents[slot];
            if (!is(item)) continue;
            int taken = Math.min(amount, item.getAmount());
            amount -= taken;
            if (taken == item.getAmount()) {
                player.getInventory().setItem(slot, null);
            } else {
                item.setAmount(item.getAmount() - taken);
                player.getInventory().setItem(slot, item);
            }
        }
    }

    public void registerRecipe() {
        ShapedRecipe recipe = new ShapedRecipe(key, create(1));
        recipe.shape(plugin.getConfig().getStringList("totem.forme").toArray(String[]::new));
        ConfigurationSection ingredients = plugin.getConfig().getConfigurationSection("totem.ingredients");
        if (ingredients == null) throw new IllegalStateException("config.yml : totem.ingredients manquant");
        for (String symbol : ingredients.getKeys(false)) {
            String name = ingredients.getString(symbol, "");
            Material material = Material.matchMaterial(name);
            if (material == null) throw new IllegalStateException("config.yml : objet inconnu " + name);
            recipe.setIngredient(symbol.charAt(0), material);
        }
        plugin.getServer().addRecipe(recipe);
    }
}
