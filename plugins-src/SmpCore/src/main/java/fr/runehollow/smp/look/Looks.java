package fr.runehollow.smp.look;

import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;

import java.util.List;

/** Relie un objet maison à sa texture (voir textures/fabrique.py). */
public final class Looks {

    private Looks() {
    }

    /** Retourne true si l'apparence a changé. Sans le pack, l'objet garde l'aspect de sa base. */
    public static boolean apply(ItemMeta meta, String texture) {
        CustomModelDataComponent data = meta.getCustomModelDataComponent();
        if (data.getStrings().equals(List.of(texture))) return false;
        data.setStrings(List.of(texture));
        meta.setCustomModelDataComponent(data);
        return true;
    }
}
