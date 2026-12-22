package fr.runehollow.smp.hardcore;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Menus en coffre : Geyser les affiche tels quels sur Bedrock, rien à faire en double. */
public final class SoulMenu implements Listener {

    private static final int PER_PAGE = 45;
    private final HardcoreModule module;

    public SoulMenu(HardcoreModule module) {
        this.module = module;
    }

    /** Un menu connaît l'action de chacune de ses cases. */
    private static final class Holder implements InventoryHolder {
        private final Map<Integer, Consumer<Player>> actions = new HashMap<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public void open(Player player, int page) {
        List<Soul> dead = module.registry().allDead();
        if (dead.isEmpty()) {
            player.closeInventory();
            player.sendMessage(module.messages().get("aucun-mort"));
            return;
        }
        int pages = (dead.size() + PER_PAGE - 1) / PER_PAGE;
        int current = Math.clamp(page, 0, pages - 1);
        Holder holder = create(54, "Royaume des morts (" + (current + 1) + "/" + pages + ")");
        int first = current * PER_PAGE;
        for (int i = first; i < Math.min(dead.size(), first + PER_PAGE); i++) {
            Soul soul = dead.get(i);
            put(holder, i - first, head(soul), p -> confirm(p, soul.id()));
        }
        if (current > 0) {
            put(holder, 45, icon(Material.ARROW, "Page précédente", List.of()), p -> open(p, current - 1));
        }
        if (current < pages - 1) {
            put(holder, 53, icon(Material.ARROW, "Page suivante", List.of()), p -> open(p, current + 1));
        }
        player.openInventory(holder.inventory);
    }

    private void confirm(Player player, UUID id) {
        Soul soul = module.registry().dead(id).orElse(null);
        if (soul == null) {
            player.sendMessage(module.messages().get("plus-mort"));
            open(player, 0);
            return;
        }
        int cost = module.rules().cost(soul.revivals());
        Holder holder = create(27, "Ramener " + soul.name() + " ?");
        put(holder, 11, icon(Material.LIME_WOOL, "Ramener " + soul.name(),
                List.of("Coût : " + cost + " Totem(s) d'âme", "Tu en as : " + module.totem().count(player))), p -> {
            p.closeInventory();
            module.payAndRevive(p, id);
        });
        put(holder, 13, head(soul), p -> { });
        put(holder, 15, icon(Material.RED_WOOL, "Retour", List.of()), p -> open(p, 0));
        player.openInventory(holder.inventory);
    }

    private Holder create(int size, String title) {
        Holder holder = new Holder();
        holder.inventory = module.plugin().getServer().createInventory(holder, size, Component.text(title));
        return holder;
    }

    private static void put(Holder holder, int slot, ItemStack item, Consumer<Player> action) {
        holder.inventory.setItem(slot, item);
        holder.actions.put(slot, action);
    }

    private ItemStack head(Soul soul) {
        List<String> lore = new ArrayList<>();
        lore.add(soul.cause());
        lore.add("Le " + HardcoreModule.date(soul.diedAt()));
        lore.add("Lieu : " + soul.place());
        lore.add("Coût : " + module.rules().cost(soul.revivals()) + " Totem(s) d'âme");
        ItemStack item = icon(Material.PLAYER_HEAD, soul.name(), lore);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwningPlayer(module.plugin().getServer().getOfflinePlayer(soul.id()));
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack icon(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.customName(plain(name, NamedTextColor.WHITE));
        meta.lore(lore.stream().map(line -> plain(line, NamedTextColor.GRAY)).toList());
        item.setItemMeta(meta);
        return item;
    }

    private static Component plain(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) return;
        event.setCancelled(true);
        if (event.getRawSlot() >= holder.inventory.getSize()) return;
        Consumer<Player> action = holder.actions.get(event.getRawSlot());
        if (action == null || !(event.getWhoClicked() instanceof Player player)) return;
        // Changer d'inventaire pendant l'événement est interdit : on attend un tick.
        module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> {
            if (player.isOnline() && !player.isDead()
                    && player.getOpenInventory().getTopInventory().getHolder() == holder) {
                action.accept(player);
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }
}
