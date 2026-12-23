package fr.runehollow.smp.welcome;

import fr.runehollow.smp.util.ActionBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.NamespacedKey;
import org.bukkit.Statistic;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.persistence.PersistentDataType;

/** Premières minutes de jeu : une mort ramène au spawn avec tout son stuff, et aucun combat entre joueurs. */
public final class Newcomers implements Listener {

    private final WelcomeModule module;
    private final NamespacedKey flag;

    Newcomers(WelcomeModule module) {
        this.module = module;
        this.flag = new NamespacedKey(module.plugin(), "debutant");
    }

    /** Secondes de jeu restantes, 0 pour un joueur confirmé. */
    public long left(Player player) {
        long minutes = Math.max(0, module.plugin().getConfig().getLong("debutant.minutes"));
        return Math.max(0, minutes * 60 - player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20);
    }

    public boolean is(Player player) {
        return left(player) > 0;
    }

    /** Appelé chaque seconde. */
    void tick(Player player) {
        long left = left(player);
        var data = player.getPersistentDataContainer();
        if (left > 0) {
            if (!data.has(flag, PersistentDataType.BYTE)) data.set(flag, PersistentDataType.BYTE, (byte) 1);
            if (left == 300 || left == 60) player.sendMessage(module.messages().get("debutant-bientot", "minutes", left / 60));
        } else if (data.has(flag, PersistentDataType.BYTE)) {
            data.remove(flag);
            player.showTitle(Title.title(module.messages().get("debutant-fin-titre"), module.messages().get("debutant-fin-sous-titre")));
            player.sendMessage(module.messages().get("debutant-fin"));
        }
    }

    /**
     * Annuler la mort suffit : le stuff reste en place, et les autres modules (tombe, bannissement, argent,
     * race, primes, guerre) ignorent une mort annulée.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        if (!is(player)) return;
        event.setCancelled(true);
        var health = player.getAttribute(Attribute.MAX_HEALTH);
        event.setReviveHealth(health == null ? 20 : health.getValue());
        module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> {
            if (!player.isOnline()) return;
            player.leaveVehicle();
            player.setFallDistance(0);
            player.setFireTicks(0);
            player.setFoodLevel(20);
            player.setNoDamageTicks(60);
            player.teleport(module.spawn());
            player.sendMessage(module.messages().get("debutant-mort", "minutes", (left(player) + 59) / 60));
        });
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = module.combat().attacker(event.getDamager());
        if (attacker == null || attacker.equals(victim)) return;
        Component reason = is(attacker) ? module.messages().get("debutant-pvp-toi")
                : is(victim) ? module.messages().get("debutant-pvp", "joueur", victim.getName()) : null;
        if (reason == null) return;
        event.setCancelled(true);
        ActionBar.show(attacker, reason);
    }
}
