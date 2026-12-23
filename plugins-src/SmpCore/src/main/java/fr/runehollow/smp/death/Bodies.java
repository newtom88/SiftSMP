package fr.runehollow.smp.death;

import org.bukkit.Statistic;
import org.bukkit.OfflinePlayer;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Le corps d'un joueur qui se déconnecte en plein combat reste quelques secondes, à sa place et avec sa vie.
 * S'il est tué, c'est une vraie mort : tombe, prime, guerre et perte de la race comme d'habitude.
 */
final class Bodies implements Listener {

    /** player : l'objet du joueur parti. Il n'est plus connecté, mais garde son inventaire et sa position. */
    private record Body(Player player, UUID enemy, Mannequin shell, Chunk chunk) {
    }

    /** Ce qui est arrivé pendant l'absence, à appliquer au retour. health 0 : tué. */
    private record Outcome(double health, long until) {
    }

    private final DeathModule module;
    private final Map<UUID, Body> bodies = new HashMap<>();
    private final Map<UUID, Outcome> outcomes = new HashMap<>();

    Bodies(DeathModule module) {
        this.module = module;
    }

    void leave(Player player, Player enemy) {
        int seconds = module.plugin().getConfig().getInt("combat.corps");
        if (seconds <= 0 || player.isDead() || module.hardcore().registry().dead(player.getUniqueId()).isPresent()) return;
        Location at = player.getLocation();
        Mannequin shell = at.getWorld().spawn(at, Mannequin.class, body -> dress(body, player));
        Chunk chunk = at.getChunk();
        chunk.addPluginChunkTicket(module.plugin());
        bodies.put(player.getUniqueId(), new Body(player, enemy == null ? null : enemy.getUniqueId(), shell, chunk));
        module.plugin().getServer().getScheduler().runTaskLater(module.plugin(), () -> {
            Body body = bodies.get(player.getUniqueId());
            if (body != null && body.shell().equals(shell)) survive(body);
        }, seconds * 20L);
    }

    private static void dress(Mannequin body, Player player) {
        body.setPersistent(false);
        body.setProfile(ResolvableProfile.resolvableProfile(player.getPlayerProfile()));
        body.customName(Component.text(player.getName()));
        body.setCustomNameVisible(true);
        for (Attribute attribute : new Attribute[]{Attribute.MAX_HEALTH, Attribute.KNOCKBACK_RESISTANCE}) {
            var from = player.getAttribute(attribute);
            var to = body.getAttribute(attribute);
            if (from != null && to != null) to.setBaseValue(from.getValue());
        }
        var life = body.getAttribute(Attribute.MAX_HEALTH);
        body.setHealth(Math.clamp(player.getHealth(), 0.5, life == null ? 20 : life.getValue()));
        EntityEquipment worn = body.getEquipment();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                EquipmentSlot.HAND, EquipmentSlot.OFF_HAND}) {
            ItemStack item = player.getInventory().getItem(slot);
            // Le Totem d'immortalité protège un joueur présent, pas un corps abandonné : il ira dans la tombe.
            if (item != null && item.getType() != org.bukkit.Material.TOTEM_OF_UNDYING) worn.setItem(slot, item.clone());
        }
        player.getActivePotionEffects().forEach(body::addPotionEffect);
    }

    private Body of(org.bukkit.entity.Entity shell) {
        return bodies.values().stream().filter(b -> b.shell().equals(shell)).findFirst().orElse(null);
    }

    /** Ses protections valent aussi pour son corps : son clan ne peut pas le tuer par erreur. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        Body body = event.getEntity() instanceof Mannequin ? of(event.getEntity()) : null;
        if (body == null) return;
        Player attacker = module.hardcore().combat().attacker(event);
        if (attacker != null && module.clans().registry().friends(attacker.getUniqueId(), body.player().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        Body body = event.getEntity() instanceof Mannequin ? of(event.getEntity()) : null;
        if (body == null) return;
        // Son équipement est une copie : les vrais objets vont dans la tombe.
        event.getDrops().clear();
        event.setDroppedExp(0);
        Player killer = event.getEntity().getKiller();
        if (killer == null && body.enemy() != null) killer = module.plugin().getServer().getPlayer(body.enemy());
        forget(body);
        kill(body.player(), killer);
    }

    /** Une mort ordinaire pour tous les autres modules, à ceci près que le joueur n'est plus là. */
    private void kill(Player player, Player killer) {
        player.setKiller(killer);
        List<ItemStack> drops = new ArrayList<>();
        for (ItemStack item : player.getInventory().getContents()) if (item != null && !item.isEmpty()) drops.add(item);
        DamageSource.Builder source = DamageSource.builder(killer == null ? DamageType.GENERIC : DamageType.PLAYER_ATTACK);
        if (killer != null) source.withCausingEntity(killer).withDirectEntity(killer);
        Component message = Component.text(player.getName() + (killer == null ? " est mort en fuyant un combat"
                : " a fui un combat et a été tué par " + killer.getName()));
        PlayerDeathEvent death = new PlayerDeathEvent(player, source.build(), drops, 0, 0, 0, 0, message, false);
        module.plugin().getServer().getPluginManager().callEvent(death);
        // Seconde chance ou serveur figé : il est vivant, avec peu de vie.
        if (death.isCancelled()) {
            save(player, Math.max(1, death.getReviveHealth()));
            return;
        }
        // Sinon sa prochaine vie compterait aussi la durée de celle-ci.
        OfflinePlayer record = module.plugin().getServer().getOfflinePlayer(player.getUniqueId());
        record.setStatistic(Statistic.TIME_SINCE_DEATH, 0);
        record.incrementStatistic(Statistic.DEATHS);
        // Sans tombe possible (dans le vide), les objets tombent là où il était.
        for (ItemStack rest : death.getDrops()) player.getWorld().dropItemNaturally(player.getLocation(), rest);
        save(player, 0);
    }

    private void survive(Body body) {
        double health = body.shell().isValid() ? body.shell().getHealth() : body.player().getHealth();
        forget(body);
        save(body.player(), health);
    }

    private void forget(Body body) {
        bodies.remove(body.player().getUniqueId());
        body.chunk().removePluginChunkTicket(module.plugin());
        if (!body.shell().isDead()) body.shell().remove();
    }

    /** Écrit dans sa sauvegarde, et retenu aussi en mémoire : il est peut-être déjà en train de revenir. */
    private void save(Player player, double health) {
        outcomes.put(player.getUniqueId(), new Outcome(health, System.currentTimeMillis() + 120_000));
        Player back = module.plugin().getServer().getPlayer(player.getUniqueId());
        if (back != null) return;
        if (health <= 0) strip(player);
        else limit(player, health);
        player.saveData();
    }

    private static void strip(Player player) {
        player.getInventory().clear();
        player.setLevel(0);
        player.setExp(0);
    }

    private static void limit(Player player, double health) {
        if (!player.isDead() && health < player.getHealth()) player.setHealth(health);
    }

    /** Avant tout autre module : un mort ne doit pas revenir avec le stuff qui est dans sa tombe. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Body body = bodies.get(player.getUniqueId());
        if (body != null) {
            Location at = body.shell().getLocation();
            limit(player, body.shell().getHealth());
            forget(body);
            player.teleport(at);
            return;
        }
        Outcome outcome = outcomes.remove(player.getUniqueId());
        if (outcome == null || outcome.until() < System.currentTimeMillis()) return;
        if (outcome.health() <= 0) strip(player);
        else limit(player, outcome.health());
    }

    /** Arrêt du serveur : personne ne meurt à cause d'un redémarrage. */
    void stop() {
        List.copyOf(bodies.values()).forEach(this::survive);
    }
}
