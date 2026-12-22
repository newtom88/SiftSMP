package fr.runehollow.smp.job;

import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Lit et écrit les enchantements maison. Ils sont enregistrés dans l'objet et affichés dans
 * sa description : visibles sur Java et Bedrock, conservés à l'enclume et en netherite.
 */
public final class Enchanter {

    private final Map<JobEnchant, NamespacedKey> keys = new EnumMap<>(JobEnchant.class);

    public Enchanter(JavaPlugin plugin) {
        for (JobEnchant enchant : JobEnchant.values()) keys.put(enchant, new NamespacedKey(plugin, enchant.key()));
    }

    public int level(ItemStack item, JobEnchant enchant) {
        if (item == null || item.isEmpty() || !item.hasItemMeta() || !enchant.fits(item.getType().name())) return 0;
        Integer level = item.getItemMeta().getPersistentDataContainer().get(keys.get(enchant), PersistentDataType.INTEGER);
        return level == null ? 0 : Math.clamp(level, 0, JobEnchant.MAX);
    }

    /** Valeur de l'effet, 0 si l'objet n'a pas l'enchantement. */
    public int value(ItemStack item, JobEnchant enchant) {
        return enchant.value(level(item, enchant));
    }

    public void apply(ItemStack item, JobEnchant enchant, int level) {
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(keys.get(enchant), PersistentDataType.INTEGER, level);
        List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
        lore.removeIf(line -> isLine(PlainTextComponentSerializer.plainText().serialize(line), enchant));
        lore.addFirst(Menu.line(enchant.label() + " " + JobEnchant.roman(level), NamedTextColor.LIGHT_PURPLE));
        meta.lore(lore);
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
    }

    /** Exactement "Filon II", pour ne jamais effacer une autre ligne. */
    static boolean isLine(String text, JobEnchant enchant) {
        for (int level = 1; level <= JobEnchant.MAX; level++) {
            if (text.equals(enchant.label() + " " + JobEnchant.roman(level))) return true;
        }
        return false;
    }
}
