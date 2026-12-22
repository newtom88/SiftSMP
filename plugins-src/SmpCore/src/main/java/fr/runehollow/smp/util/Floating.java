package fr.runehollow.smp.util;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

/** Textes et objets flottants, retrouvés grâce à une étiquette après un redémarrage. */
public final class Floating {

    private final NamespacedKey key;

    public Floating(JavaPlugin plugin, String name) {
        this.key = new NamespacedKey(plugin, name);
    }

    public TextDisplay text(Location at, String id, Component text) {
        return at.getWorld().spawn(at, TextDisplay.class, display -> {
            display.text(text);
            display.setBillboard(Display.Billboard.CENTER);
            display.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        });
    }

    public void item(Location at, String id, ItemStack item) {
        at.getWorld().spawn(at, ItemDisplay.class, display -> {
            display.setItemStack(item.asOne());
            display.setBillboard(Display.Billboard.VERTICAL);
            Transformation size = display.getTransformation();
            display.setTransformation(new Transformation(size.getTranslation(), size.getLeftRotation(),
                    new Vector3f(0.5f), size.getRightRotation()));
            display.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        });
    }

    /** null si l'entité n'appartient pas à ce groupe. */
    public String id(Entity entity) {
        return entity.getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    /** Le chunk doit être chargé. */
    public void remove(Location near, String id) {
        for (Entity entity : near.getWorld().getNearbyEntitiesByType(Display.class, near, 4)) {
            if (id.equals(id(entity))) entity.remove();
        }
    }
}
