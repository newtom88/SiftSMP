package fr.runehollow.smp.util;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/** Bonus permanents venant de plusieurs modules, recalculés régulièrement : rien à nettoyer quand l'un d'eux cesse. */
public final class Perks {

    /** "percent" : 0.05 = +5 % ; sinon la valeur est ajoutée telle quelle. */
    public record Perk(String key, Attribute attribute, double amount, boolean percent) {
    }

    private final JavaPlugin plugin;
    private final List<Function<Player, List<Perk>>> sources = new ArrayList<>();

    public Perks(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> plugin.getServer().getOnlinePlayers().forEach(this::refresh), 40, 40);
    }

    public void source(Function<Player, List<Perk>> source) {
        sources.add(source);
    }

    public static Attribute attribute(String name) {
        NamespacedKey key = name == null ? null : NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        return key == null ? null : Registry.ATTRIBUTE.get(key);
    }

    public void refresh(Player player) {
        Map<NamespacedKey, Perk> wanted = new HashMap<>();
        for (Function<Player, List<Perk>> source : sources) {
            for (Perk perk : source.apply(player)) {
                if (perk.amount() != 0) wanted.put(new NamespacedKey(plugin, "bonus_" + perk.key()), perk);
            }
        }
        for (Attribute attribute : Registry.ATTRIBUTE) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance == null) continue;
            for (AttributeModifier modifier : List.copyOf(instance.getModifiers())) {
                NamespacedKey key = modifier.getKey();
                if (!key.getNamespace().equals(plugin.namespace()) || !key.getKey().startsWith("bonus_")) continue;
                Perk perk = wanted.get(key);
                if (perk != null && perk.attribute().equals(attribute) && perk.amount() == modifier.getAmount()) wanted.remove(key);
                else instance.removeModifier(key);
            }
        }
        wanted.forEach((key, perk) -> {
            AttributeInstance instance = player.getAttribute(perk.attribute());
            if (instance != null) {
                instance.addTransientModifier(new AttributeModifier(key, perk.amount(), perk.percent()
                        ? AttributeModifier.Operation.ADD_SCALAR : AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
            }
        });
        AttributeInstance health = player.getAttribute(Attribute.MAX_HEALTH);
        if (health != null && !player.isDead() && player.getHealth() > health.getValue()) player.setHealth(health.getValue());
    }
}
