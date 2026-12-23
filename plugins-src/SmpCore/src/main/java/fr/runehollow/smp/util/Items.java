package fr.runehollow.smp.util;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Listes d'objets de config.yml, une par ligne : "BREAD 16". */
public final class Items {

    private Items() {
    }

    public static List<ItemStack> read(List<String> lines, Consumer<String> warn) {
        List<ItemStack> items = new ArrayList<>();
        for (String line : lines) {
            String[] parts = line.trim().split("\\s+");
            Material material = Material.matchMaterial(parts[0]);
            int amount = -1;
            try {
                amount = parts.length == 1 ? 1 : Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                // Signalé juste en dessous.
            }
            if (material == null || !material.isItem() || amount < 1 || amount > 2304) {
                warn.accept("objet invalide : " + line);
                continue;
            }
            for (int left = amount; left > 0; left -= material.getMaxStackSize()) {
                items.add(new ItemStack(material, Math.min(left, material.getMaxStackSize())));
            }
        }
        return items;
    }

    /** IRON_INGOT -> "iron ingot" */
    public static String readable(Material material) {
        return material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** Coupe un texte en lignes courtes, lisibles dans une description. */
    public static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!line.isEmpty() && line.length() + word.length() >= width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) line.append(' ');
            line.append(word);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }
}
