package fr.runehollow.smp.hardcore;

import java.util.HashSet;
import java.util.Set;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.Event;
import org.bukkit.entity.Creeper;
import org.bukkit.block.Block;
import org.bukkit.Tag;
import org.bukkit.Material;
import org.bukkit.Location;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import fr.runehollow.smp.util.Messages;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Suit les combats entre joueurs : pas de téléportation, et fuite annoncée à tous. */
public final class CombatTracker implements Listener {

    private final JavaPlugin plugin;
    private final Messages messages;
    private final Map<UUID, Long> until = new HashMap<>();
    /** Règles des autres modules : clan, débutants, spawn... Une seule suffit à protéger la victime. */
    private final List<BiPredicate<Player, Player>> truces = new ArrayList<>();
    /** Expulsions qu'un joueur peut provoquer lui-même : elles comptent comme un départ. */
    private static final Set<String> OWN_FAULT = Set.of("SPAM", "ILLEGAL_CHARACTERS", "SELF_INTERACTION", "ILLEGAL_ACTION", "INVALID_PAYLOAD");
    private final Set<UUID> provoked = new HashSet<>();
    private Blast blast;
    private BiConsumer<Player, Player> fled = (player, enemy) -> { };
    /** Dernier adversaire de chacun, à qui revient la mort de celui qui fuit. */
    private final Map<UUID, UUID> enemies = new HashMap<>();

    /** Une ancre ou un lit que quelqu'un vient de faire exploser. */
    private record Blast(Player author, Location at, long time) {
    }

    public CombatTracker(JavaPlugin plugin, Messages messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    /** Appelé chaque seconde. */
    public void tick() {
        long now = System.currentTimeMillis();
        until.entrySet().removeIf(entry -> {
            if (entry.getValue() > now) return false;
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (player != null) player.sendMessage(messages.get("combat-fin"));
            return true;
        });
    }

    public boolean inCombat(UUID id) {
        return until.getOrDefault(id, 0L) > System.currentTimeMillis();
    }

    /** true, avec un message : en plein combat, on ne met ni ses affaires ni son argent à l'abri. */
    public boolean refuses(Player player) {
        if (!inCombat(player.getUniqueId())) return false;
        player.sendMessage(messages.get("combat-abri"));
        return true;
    }

    public void clear(UUID id) {
        until.remove(id);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = attacker(event);
        if (attacker != null) fight(attacker, victim);
    }

    private void fight(Player attacker, Player victim) {
        if (attacker.equals(victim)) return;
        tag(victim);
        tag(attacker);
        enemies.put(victim.getUniqueId(), attacker.getUniqueId());
        enemies.put(attacker.getUniqueId(), victim.getUniqueId());
    }

    /** true si l'attaquant n'a pas le droit de blesser cette victime. Sert aux explosions de blocs, sans auteur pour Minecraft. */
    public void truce(BiPredicate<Player, Player> rule) {
        truces.add(rule);
    }

    /** Appelé quand un joueur quitte volontairement un combat. L'adversaire peut être null. */
    public void onFlee(BiConsumer<Player, Player> action) {
        fled = action;
    }

    // ─── Ancres et lits ─────────────────────────────────────────────────

    /** L'explosion a lieu juste après le clic, dans le même tick. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDetonate(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || block == null || event.useInteractedBlock() == Event.Result.DENY) return;
        if (block.getType() != Material.RESPAWN_ANCHOR && !Tag.BEDS.isTagged(block.getType())) return;
        blast = new Blast(event.getPlayer(), block.getLocation(), System.currentTimeMillis());
    }

    /** L'auteur de cette explosion de bloc, null si personne. */
    private Player author(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.BLOCK_EXPLOSION || blast == null) return null;
        Location at = event.getEntity().getLocation();
        return System.currentTimeMillis() - blast.time() < 250 && at.getWorld().equals(blast.at().getWorld())
                && at.distanceSquared(blast.at()) < 144 ? blast.author() : null;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlast(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player author = author(event);
        if (author == null || author.equals(victim)) return;
        if (truces.stream().anyMatch(rule -> rule.test(author, victim))) event.setCancelled(true);
        // La mort lui revient : prime, guerre et tombe.
        else victim.setKiller(author);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlasted(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player author = author(event);
        if (author != null) fight(author, victim);
    }

    private void tag(Player player) {
        if (!player.isOnline() || player.isDead()) return;
        long end = System.currentTimeMillis() + plugin.getConfig().getLong("combat.duree", 15) * 1000;
        if (until.put(player.getUniqueId(), end) == null) player.sendMessage(messages.get("combat-entree"));
    }

    /** Le joueur derrière un coup, même indirect : cristal de l'End, TNT, wagonnet, nuage de potion... null sinon. */
    public Player attacker(EntityDamageByEntityEvent event) {
        Player direct = attacker(event.getDamager());
        if (direct != null) return direct;
        return event.getDamageSource().getCausingEntity() instanceof Player player ? player : null;
    }

    /** Le joueur derrière une entité : main, projectile, TNT, creeper allumé ou animal. null sinon. */
    public Player attacker(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile p && p.getShooter() instanceof Player player) return player;
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player player) return player;
        if (damager instanceof Creeper creeper && creeper.getIgniter() instanceof Player player) return player;
        if (damager instanceof Tameable pet && pet.getOwnerUniqueId() != null) {
            return plugin.getServer().getPlayer(pet.getOwnerUniqueId());
        }
        return null;
    }

    /**
     * Seul un départ volontaire compte. Une connexion perdue (TIMED_OUT) laisse déjà le joueur 30 secondes en jeu,
     * et une erreur (ERRONEOUS_STATE) ou une expulsion (KICKED) n'est pas son choix.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Long end = until.remove(player.getUniqueId());
        UUID enemy = enemies.remove(player.getUniqueId());
        boolean own = provoked.remove(player.getUniqueId());
        if (end == null || end <= System.currentTimeMillis() || player.isDead()) return;
        plugin.getLogger().info(player.getName() + " a quitté en plein combat, raison : " + event.getReason());
        if (event.getReason() != PlayerQuitEvent.QuitReason.DISCONNECTED && !own) {
            plugin.getServer().broadcast(messages.get("combat-crash", "joueur", player.getName()));
            return;
        }
        plugin.getServer().broadcast(messages.get("combat-fuite", "joueur", player.getName(),
                "secondes", plugin.getConfig().getInt("combat.corps")));
        fled.accept(player, enemy == null ? null : plugin.getServer().getPlayer(enemy));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKick(PlayerKickEvent event) {
        if (OWN_FAULT.contains(event.getCause().name())) provoked.add(event.getPlayer().getUniqueId());
    }
}
