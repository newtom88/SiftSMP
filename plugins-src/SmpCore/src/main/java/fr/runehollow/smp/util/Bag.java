package fr.runehollow.smp.util;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Compter, prendre et ranger dans l'inventaire. Seuls les objets identiques au modèle comptent. */
public final class Bag {

    private Bag() {
    }

    public static int count(Player player, ItemStack sample) {
        int total = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null && item.isSimilar(sample)) total += item.getAmount();
        }
        return total;
    }

    /** Combien d'exemplaires tiennent encore. */
    public static int room(Player player, ItemStack sample) {
        int free = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.isEmpty()) free += sample.getMaxStackSize();
            else if (item.isSimilar(sample)) free += Math.max(0, item.getMaxStackSize() - item.getAmount());
        }
        return free;
    }

    public static void remove(Player player, ItemStack sample, int amount) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int slot = 0; slot < contents.length && amount > 0; slot++) {
            ItemStack item = contents[slot];
            if (item == null || !item.isSimilar(sample)) continue;
            int taken = Math.min(amount, item.getAmount());
            amount -= taken;
            item.setAmount(item.getAmount() - taken);
            contents[slot] = item.getAmount() == 0 ? null : item;
        }
        player.getInventory().setStorageContents(contents);
    }
}
