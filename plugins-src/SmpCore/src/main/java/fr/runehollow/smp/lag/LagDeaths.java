package fr.runehollow.smp.lag;

import fr.runehollow.smp.hardcore.HardcoreModule;
import io.papermc.paper.event.packet.ClientTickEndEvent;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Une mort causée par un serveur figé ou une connexion coupée ne compte pas. */
final class LagDeaths implements Listener {

    private static final long DAY = 86_400_000;

    private final HardcoreModule hardcore;
    private final LagClock clock = new LagClock();
    /** Dernier signe de vie du jeu de chaque joueur : il en envoie un par tick, même immobile. */
    private final Map<UUID, Long> heard = new ConcurrentHashMap<>();
    /** Sauvetages pour coupure de connexion, sur 24 h : débrancher le câble ne doit pas devenir une technique. */
    private final Map<UUID, ArrayDeque<Long>> saves = new HashMap<>();
    private final Map<UUID, Long> shielded = new HashMap<>();

    LagDeaths(HardcoreModule hardcore) {
        this.hardcore = hardcore;
    }

    void start() {
        hardcore.plugin().getServer().getScheduler().runTaskTimer(hardcore.plugin(), () -> clock.tick(System.currentTimeMillis(), 1500), 1, 1);
    }

    double tps() {
        return clock.tps(System.currentTimeMillis());
    }

    @EventHandler
    public void onTick(ClientTickEndEvent event) {
        heard.put(event.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    /** Jamais entendu : ce client n'envoie pas ce signal, on ne peut rien conclure. */
    private boolean silent(Player player, long now) {
        Long last = heard.get(player.getUniqueId());
        return last != null && now - last >= Math.max(1, hardcore.plugin().getConfig().getLong("mort-lag.silence")) * 1000;
    }

    private boolean spend(UUID id, long now) {
        ArrayDeque<Long> used = saves.computeIfAbsent(id, i -> new ArrayDeque<>());
        used.removeIf(at -> now - at > DAY);
        if (used.size() >= hardcore.plugin().getConfig().getInt("mort-lag.par-jour")) return false;
        used.addLast(now);
        return true;
    }

    /** Avant tout le reste : pour les autres modules, cette mort n'existe pas. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        var config = hardcore.plugin().getConfig();
        Player player = event.getPlayer();
        EntityDamageEvent last = player.getLastDamageCause();
        if (!config.getBoolean("mort-lag.actif") || last != null && last.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        long now = System.currentTimeMillis();
        boolean server = clock.lagging(now, config.getDouble("mort-lag.tps"), 5000);
        // En combat contre un joueur, une coupure ne sauve pas : elle serait trop facile à provoquer.
        boolean network = !server && silent(player, now) && !hardcore.combat().inCombat(player.getUniqueId()) && spend(player.getUniqueId(), now);
        if (!server && !network) return;
        event.setCancelled(true);
        var health = player.getAttribute(Attribute.MAX_HEALTH);
        event.setReviveHealth(health == null ? 20 : health.getValue());
        shielded.put(player.getUniqueId(), now + 10_000);
        hardcore.plugin().getLogger().info("Mort par lag annulée pour " + player.getName() + " ("
                + (server ? "serveur, " + Math.round(clock.tps(now)) + " TPS" : "connexion coupée") + ")");
        hardcore.plugin().getServer().getScheduler().runTask(hardcore.plugin(), () -> {
            if (!player.isOnline()) return;
            player.setFireTicks(0);
            player.setFallDistance(0);
            player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 300, 0));
            if (player.getY() < player.getWorld().getMinHeight()) {
                player.teleport(hardcore.plugin().getServer().getWorlds().getFirst().getSpawnLocation());
            }
            hardcore.plugin().getServer().broadcast(hardcore.messages().get(server ? "mort-lag-serveur" : "mort-lag-connexion", "joueur", player.getName()));
        });
    }

    /** Protégé tant que la connexion est coupée, puis quelques secondes pour réagir. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Long until = shielded.get(player.getUniqueId());
        if (until == null) return;
        long now = System.currentTimeMillis();
        if (silent(player, now)) shielded.put(player.getUniqueId(), now + 5000);
        else if (until < now) {
            shielded.remove(player.getUniqueId());
            return;
        }
        if (event.getCause() != EntityDamageEvent.DamageCause.KILL && event.getCause() != EntityDamageEvent.DamageCause.VOID) event.setCancelled(true);
    }

    /** La protection continue s'il revient vite : il a peut-être été éjecté au milieu du danger. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        heard.remove(id);
        if (shielded.containsKey(id)) shielded.put(id, System.currentTimeMillis() + 120_000);
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (shielded.getOrDefault(id, 0L) > System.currentTimeMillis()) shielded.put(id, System.currentTimeMillis() + 10_000);
        else shielded.remove(id);
    }
}
