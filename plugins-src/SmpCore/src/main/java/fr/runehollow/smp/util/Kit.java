package fr.runehollow.smp.util;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Contenu exact d'un inventaire. slots : la case de chaque objet, dans l'ordre, par exemple "0,3,38". */
public record Kit(String slots, byte[] items) {

    public static Kit of(Player player) {
        return of(player, item -> true);
    }

    public static Kit of(Player player, java.util.function.Predicate<ItemStack> kept) {
        ItemStack[] contents = player.getInventory().getContents();
        List<String> slots = new ArrayList<>();
        List<ItemStack> items = new ArrayList<>();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (item == null || item.isEmpty() || !kept.test(item)) continue;
            slots.add(String.valueOf(slot));
            items.add(item);
        }
        return new Kit(String.join(",", slots), items.isEmpty() ? new byte[0] : ItemStack.serializeItemsAsBytes(items));
    }

    public int count() {
        return slots.isEmpty() ? 0 : slots.split(",").length;
    }

    /** Remet chaque objet à sa place. Si elle est prise, il va ailleurs, au pire à ses pieds. */
    public void give(Player player) {
        if (slots.isEmpty()) return;
        String[] places = slots.split(",");
        ItemStack[] all = ItemStack.deserializeItemsFromBytes(items);
        for (int i = 0; i < all.length; i++) {
            int slot = Integer.parseInt(places[i]);
            ItemStack there = player.getInventory().getItem(slot);
            if (there == null || there.isEmpty()) {
                player.getInventory().setItem(slot, all[i]);
                continue;
            }
            for (ItemStack rest : player.getInventory().addItem(all[i]).values()) player.getWorld().dropItem(player.getLocation(), rest);
        }
    }
}
