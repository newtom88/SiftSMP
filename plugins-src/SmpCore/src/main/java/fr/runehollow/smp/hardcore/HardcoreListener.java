package fr.runehollow.smp.hardcore;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.logging.Level;

public final class HardcoreListener implements Listener {

    private final HardcoreModule module;
    private final JavaPlugin plugin;
    private final CombatTracker combat;
    private final SoulMenu menu;

    public HardcoreListener(HardcoreModule module, CombatTracker combat, SoulMenu menu) {
        this.module = module;
        this.plugin = module.plugin();
        this.combat = combat;
        this.menu = menu;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void renameFlight(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        if (combat.isFleeing(player.getUniqueId())) {
            event.deathMessage(module.messages().get("combat-fuite", "joueur", player.getName()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        combat.clear(player.getUniqueId());
        Component message = event.deathMessage();
        String cause = message == null ? player.getName() + " est mort"
                : PlainTextComponentSerializer.plainText().serialize(message);
        Location at = player.getLocation();
        String place = at.getWorld().getName() + " " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ();
        try {
            module.registry().die(player.getUniqueId(), player.getName(), cause, System.currentTimeMillis(), place);
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Mort de " + player.getName()
                    + " NON enregistrée sur disque : il reste banni jusqu'au prochain redémarrage.", e);
        }
        module.fireDeath(player.getUniqueId());
        plugin.getServer().broadcast(module.messages().get("mort-annonce", "joueur", player.getName()));
        // Au tick suivant : le stuff est tombé, on peut faire réapparaître puis éjecter.
        plugin.getServer().getScheduler().runTask(plugin, () -> eject(player));
    }

    private void eject(Player player) {
        if (!player.isOnline()) return;
        Soul soul = module.registry().dead(player.getUniqueId()).orElse(null);
        if (soul == null) return;
        if (player.isDead()) player.spigot().respawn();
        player.kick(module.deathScreen(soul));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onLogin(AsyncPlayerPreLoginEvent event) {
        module.registry().dead(event.getUniqueId()).ifPresent(soul ->
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, module.deathScreen(soul)));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Un tick plus tard : le joueur est entièrement chargé, y compris via Geyser.
        plugin.getServer().getScheduler().runTask(plugin, () -> welcome(player));
    }

    private void welcome(Player player) {
        if (!player.isOnline()) return;
        Soul soul = module.registry().get(player.getUniqueId(), player.getName());
        if (soul.state() == Soul.State.DEAD) {
            eject(player);
            return;
        }
        player.discoverRecipe(module.totem().key());
        // Mort en se déconnectant : il revient sur l'écran de mort.
        if (soul.state() == Soul.State.RETURNING && player.isDead()) player.spigot().respawn();

        int health = module.rules().maxHealth(soul.revivals());
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (attribute != null && attribute.getBaseValue() != health) attribute.setBaseValue(health);
        if (soul.state() != Soul.State.RETURNING) return;

        player.teleport(plugin.getServer().getWorlds().getFirst().getSpawnLocation());
        if (attribute != null) player.setHealth(attribute.getValue());
        player.setFoodLevel(20);
        player.setFireTicks(0);
        int seconds = plugin.getConfig().getInt("hardcore.protection-retour", 30);
        if (seconds > 0) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, seconds * 20, 4));
        }
        player.sendMessage(module.messages().get("retour", "coeurs", HardcoreRules.hearts(health)));
        try {
            module.registry().settle(player.getUniqueId());
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Retour de " + player.getName() + " non enregistré", e);
        }
    }

    // Pas de ignoreCancelled : un clic dans le vide arrive toujours "annulé".
    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!module.totem().is(event.getItem())) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && !player.isDead()) menu.open(player, 0);
        });
    }
}
