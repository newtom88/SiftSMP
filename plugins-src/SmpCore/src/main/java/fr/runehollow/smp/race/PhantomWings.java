package fr.runehollow.smp.race;

import fr.runehollow.smp.util.Menu;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * De vraies élytres, car Java et Bedrock ne savent planer qu'avec elles. Elles sont
 * incassables, collées au joueur, et ne peuvent ni se jeter, ni se vendre, ni se piller.
 */
public final class PhantomWings implements Listener {

    private final NamespacedKey key;

    public PhantomWings(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "ailes_phantom");
    }

    private ItemStack create() {
        ItemStack wings = Menu.icon(Material.ELYTRA, "Ailes de Phantom", "Elles font partie de toi.");
        ItemMeta meta = wings.getItemMeta();
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.BINDING_CURSE, 1, true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        wings.setItemMeta(meta);
        return wings;
    }

    private boolean is(ItemStack item) {
        return item != null && item.getType() == Material.ELYTRA && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    /** Remet les ailes si elles manquent. Un plastron porté est rendu, jamais détruit. */
    public void equip(Player player) {
        ItemStack worn = player.getInventory().getChestplate();
        if (is(worn)) return;
        remove(player);
        player.getInventory().setChestplate(create());
        if (worn == null || worn.isEmpty()) return;
        for (ItemStack rest : player.getInventory().addItem(worn).values()) {
            player.getWorld().dropItem(player.getLocation(), rest);
        }
    }

    public void remove(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            if (is(contents[slot])) player.getInventory().setItem(slot, null);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (is(event.getCurrentItem()) || is(event.getCursor())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (is(event.getItemDrop().getItemStack())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::is);
    }
}
