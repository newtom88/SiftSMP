package fr.runehollow.smp.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Menu en coffre où chaque case porte son action. Geyser l'affiche tel quel sur Bedrock.
 * Toutes les actions passent par un simple clic : pas de clic droit ni de Maj, absents au tactile.
 */
public final class Menu implements InventoryHolder {

    private static final TextColor TITLE = TextColor.color(0x4B2A80);

    /** Bouton vers le menu principal : pour qui, et ce qu'il ouvre. */
    private static Predicate<Player> homeAllowed = player -> false;
    private static Consumer<Player> home = player -> { };

    private final Inventory inventory;
    private final Map<Integer, Consumer<Player>> actions = new HashMap<>();

    public Menu(int size, String title) {
        inventory = Bukkit.createInventory(this, size, Component.text(title, TITLE, TextDecoration.BOLD));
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
        int corner = inventory.getSize() - 9;
        if (inventory.getItem(corner) == null && homeAllowed.test(player)) {
            set(corner, icon(Material.NETHER_STAR, "Menu principal"), p -> {
                if (homeAllowed.test(p)) home.accept(p);
            });
        }
        frame();
        player.openInventory(inventory);
    }

    public static void home(Predicate<Player> allowed, Consumer<Player> open) {
        homeAllowed = allowed;
        home = open;
    }

    /** Cadre violet. Une liste, qui commence à la première case, n'en a que sur la dernière ligne. */
    private void frame() {
        int size = inventory.getSize();
        boolean list = inventory.getItem(0) != null;
        ItemStack pane = new ItemStack(Material.PURPLE_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        meta.customName(Component.space());
        meta.setHideTooltip(true);
        pane.setItemMeta(meta);
        for (int slot = 0; slot < size; slot++) {
            boolean bottom = slot >= size - 9;
            boolean border = slot < 9 || slot % 9 == 0 || slot % 9 == 8;
            if ((bottom || border && !list) && inventory.getItem(slot) == null) inventory.setItem(slot, pane);
        }
    }

    /** Bouton de menu, avec les couleurs communes à tout le serveur. */
    public static ItemStack icon(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (name != null) meta.customName(line(name, nameColor(material)).decorate(TextDecoration.BOLD));
        meta.lore(lines(lore));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        item.setItemMeta(meta);
        return item;
    }

    private static NamedTextColor nameColor(Material material) {
        return switch (material) {
            case LIME_WOOL, LIME_STAINED_GLASS_PANE, LIME_DYE, LIME_BANNER -> NamedTextColor.GREEN;
            case RED_WOOL, BARRIER -> NamedTextColor.RED;
            case GRAY_WOOL, GRAY_STAINED_GLASS_PANE, GRAY_BANNER -> NamedTextColor.GRAY;
            case ARROW, YELLOW_STAINED_GLASS_PANE -> NamedTextColor.YELLOW;
            default -> NamedTextColor.GOLD;
        };
    }

    /** ■■■■■□□□□□ */
    public static String bar(long done, long goal) {
        int full = goal <= 0 ? 10 : (int) Math.clamp(done * 10 / goal, 0, 10);
        return "■".repeat(full) + "□".repeat(10 - full);
    }

    /** Un vrai objet donné aux joueurs : son apparence ne doit jamais changer, sinon il ne s'empile plus. */
    public static ItemStack item(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (name != null) meta.customName(line(name, NamedTextColor.WHITE));
        meta.lore(java.util.Arrays.stream(lore).map(text -> line(text, NamedTextColor.GRAY)).toList());
        item.setItemMeta(meta);
        return item;
    }

    public static List<Component> lines(String... lore) {
        return java.util.Arrays.stream(lore).map(Menu::styled).toList();
    }

    /** La couleur suit le sens : action, gain, perte, ou "étiquette : valeur". */
    static Component styled(String text) {
        if (text.startsWith("Clique")) return line("▶ " + text, NamedTextColor.YELLOW);
        if (text.startsWith("+ ") || text.endsWith(" !")) return line(text, NamedTextColor.GREEN);
        if (text.startsWith("- ") || text.startsWith("Verrouillé") || text.startsWith("Il faut")) return line(text, NamedTextColor.RED);
        if (text.startsWith("■") || text.startsWith("□")) return line(text, NamedTextColor.LIGHT_PURPLE);
        int split = text.indexOf(" : ");
        if (split < 0) return line(text, NamedTextColor.GRAY);
        String label = text.substring(0, split);
        boolean money = label.startsWith("Prix") || label.startsWith("Achat") || label.startsWith("Vente")
                || label.startsWith("Ton argent") || label.startsWith("Total") || label.startsWith("Prime") || label.startsWith("Récompense");
        return line(label + " : ", NamedTextColor.GRAY).append(line(text.substring(split + 3), money ? NamedTextColor.GOLD : NamedTextColor.WHITE));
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
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.3f, 1.2f);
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
