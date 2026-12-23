package fr.runehollow.smp.util;

import org.bukkit.persistence.PersistentDataType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.Listener;
import org.bukkit.event.EventPriority;
import org.bukkit.event.EventHandler;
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
public final class Perks implements Listener {

    /** "percent" : 0.05 = +5 % ; sinon la valeur est ajoutée telle quelle. */
    public record Perk(String key, Attribute attribute, double amount, boolean percent) {
    }

    private final JavaPlugin plugin;
    private final NamespacedKey life;
    private final List<Function<Player, List<Perk>>> sources = new ArrayList<>();

    public Perks(JavaPlugin plugin) {
        this.plugin = plugin;
        this.life = new NamespacedKey(plugin, "vie_au_depart");
    }

    /** Les bonus ne sont pas enregistrés par Minecraft : il ramène la vie à 10 coeurs avant qu'on les remette. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (!player.isDead()) player.getPersistentDataContainer().set(life, PersistentDataType.DOUBLE, player.getHealth());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Double before = player.getPersistentDataContainer().get(life, PersistentDataType.DOUBLE);
            AttributeInstance health = player.getAttribute(Attribute.MAX_HEALTH);
            if (before == null || health == null || !player.isOnline() || player.isDead()) return;
            player.getPersistentDataContainer().remove(life);
            // Seulement si sa vie a été coupée au maximum sans bonus : un blessé reste blessé.
            boolean cut = player.getHealth() >= health.getValue() && before > player.getHealth();
            refresh(player);
            if (cut) player.setHealth(Math.min(before, health.getValue()));
        }, 2);
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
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
