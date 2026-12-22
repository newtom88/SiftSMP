package fr.runehollow.smp.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Menu en coffre où chaque case porte son action. Geyser l'affiche tel quel sur Bedrock.
 * Toutes les actions passent par un simple clic : pas de clic droit ni de Maj, absents au tactile.
 */
public final class Menu implements InventoryHolder {

    private final Inventory inventory;
    private final Map<Integer, Consumer<Player>> actions = new HashMap<>();

    public Menu(int size, String title) {
        inventory = Bukkit.createInventory(this, size, Component.text(title));
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void set(int slot, ItemStack item) {
        set(slot, item, null);
    }

    public void set(int slot, ItemStack item, Consumer<Player> action) {
        inventory.setItem(slot, item);
        if (action == null) actions.remove(slot);
        else actions.put(slot, action);
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    public static ItemStack icon(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (name != null) meta.customName(line(name, NamedTextColor.WHITE));
        meta.lore(lines(lore));
        item.setItemMeta(meta);
        return item;
    }

    public static List<Component> lines(String... lore) {
        return java.util.Arrays.stream(lore).map(text -> line(text, NamedTextColor.GRAY)).toList();
    }

    public static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    /** À enregistrer une seule fois pour tous les menus du plugin. */
    public static final class Clicks implements Listener {
        private final JavaPlugin plugin;

        public Clicks(JavaPlugin plugin) {
            this.plugin = plugin;
        }

        @EventHandler
        public void onClick(InventoryClickEvent event) {
            if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
            event.setCancelled(true);
            Consumer<Player> action = menu.actions.get(event.getRawSlot());
            if (action == null || !(event.getWhoClicked() instanceof Player player)) return;
            // Changer d'inventaire pendant l'événement est interdit : on attend un tick.
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && !player.isDead()
                        && player.getOpenInventory().getTopInventory().getHolder() == menu) {
                    action.accept(player);
                }
            });
        }

        @EventHandler
        public void onDrag(InventoryDragEvent event) {
            if (event.getView().getTopInventory().getHolder() instanceof Menu) event.setCancelled(true);
        }
    }
}
