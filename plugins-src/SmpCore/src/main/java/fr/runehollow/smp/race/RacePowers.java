package fr.runehollow.smp.race;

import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.teleport.SpotFinder;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.SmallFireball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Pouvoirs actifs : clic droit avec une épée, ou /pouvoir (utile sur mobile). */
public final class RacePowers implements Listener {

    private final RaceModule module;
    private final Map<UUID, Long> ready = new HashMap<>();
    private final Map<UUID, Long> lastUse = new HashMap<>();

    public RacePowers(RaceModule module) {
        this.module = module;
    }

    // Pas de ignoreCancelled : un clic dans le vide arrive toujours "annulé".
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            // Ouvrir un coffre ou une porte ne doit pas déclencher le pouvoir.
            Block block = event.getClickedBlock();
            if (block != null && block.getType().isInteractable() && !event.getPlayer().isSneaking()) return;
        } else if (event.getAction() != Action.RIGHT_CLICK_AIR) {
            return;
        }
        Race race = module.race(event.getPlayer());
        if (race != null && !race.power().isEmpty() && sword(event.getItem())) use(event.getPlayer());
    }

    private static boolean sword(ItemStack item) {
        return item != null && item.getType().name().endsWith("_SWORD");
    }

    /** /pouvoir : mêmes règles que le clic, épée comprise. */
    public void command(Player player) {
        Race race = module.race(player);
        if (race == null || race.power().isEmpty()) {
            player.sendMessage(module.messages().get("race-sans-pouvoir"));
        } else if (!sword(player.getInventory().getItemInMainHand())) {
            player.sendMessage(module.messages().get("race-epee"));
        } else {
            use(player);
        }
    }

    private void use(Player player) {
        if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR || module.isProtected(player)) return;
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        // Un seul clic peut envoyer deux événements (bloc puis vide).
        if (now - lastUse.getOrDefault(id, 0L) < 300) return;
        lastUse.put(id, now);
        long left = ready.getOrDefault(id, 0L) - now;
        if (left > 0) {
            ActionBar.show(player, module.messages().get("race-recharge", "secondes", (left + 999) / 1000));
            return;
        }
        Race race = module.race(player);
        boolean done = switch (race) {
            case CREEPER -> explode(player);
            case ENDER -> blink(player);
            case BLAZE -> fireball(player);
            default -> false;
        };
        if (done) {
            int seconds = Math.max(1, module.plugin().getConfig().getInt("races.recharge." + race.key()));
            ready.put(id, now + seconds * 10L * module.skills().cooldown(player));
        } else {
            ActionBar.show(player, module.messages().get("race-pouvoir-rate"));
        }
    }

    private boolean terrain() {
        return module.plugin().getConfig().getBoolean("races.degats-au-terrain");
    }

    private boolean explode(Player player) {
        float power = (float) Math.clamp(module.plugin().getConfig().getDouble("races.creeper-puissance"), 0.5, 10);
        if (module.skills().mastered(player)) power += 1;
        player.getWorld().createExplosion(player, player.getLocation(), power, false, terrain(), true);
        return true;
    }

    /** Double sécurité : l'explosion d'un joueur ne le blesse jamais lui-même. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onOwnBlast(EntityDamageByEntityEvent event) {
        if (event.getDamager().equals(event.getEntity()) && event.getEntity() instanceof Player player
                && module.race(player) == Race.CREEPER) {
            event.setCancelled(true);
        }
    }

    private boolean fireball(Player player) {
        // Maîtrisé : trois boules en éventail.
        int side = module.skills().mastered(player) ? 1 : 0;
        for (int i = -side; i <= side; i++) {
            SmallFireball ball = player.launchProjectile(SmallFireball.class,
                    player.getLocation().getDirection().rotateAroundY(Math.toRadians(12 * i)));
            ball.setIsIncendiary(terrain());
        }
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1, 1);
        return true;
    }

    /** Lieu sûr au hasard à 8 blocs maximum (14 une fois maîtrisé) : jamais dans un mur, la lave ou le vide. */
    private boolean blink(Player player) {
        Location from = player.getLocation();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int reach = module.skills().mastered(player) ? 14 : 8;
        for (int i = 0; i < 300; i++) {
            int x = random.nextInt(-reach, reach + 1);
            int y = random.nextInt(-8, 9);
            int z = random.nextInt(-reach, reach + 1);
            int distance = x * x + y * y + z * z;
            // Un bloc de moins que la portée : le recentrage sur le bloc peut ajouter un peu de distance.
            if (distance < 9 || distance > (reach - 1) * (reach - 1)) continue;
            Block feet = from.getBlock().getRelative(x, y, z);
            if (!SafeSpot.landing(feet) || SpotFinder.forbidden(player, feet.getLocation())) continue;
            Location to = feet.getLocation().add(0.5, 0, 0.5);
            to.setYaw(from.getYaw());
            to.setPitch(from.getPitch());
            player.leaveVehicle();
            if (!player.teleport(to)) return false;
            player.setFallDistance(0);
            for (Location at : new Location[]{from, to}) {
                at.getWorld().spawnParticle(Particle.PORTAL, at.clone().add(0, 1, 0), 40, 0.3, 0.6, 0.3);
                at.getWorld().playSound(at, Sound.ENTITY_ENDERMAN_TELEPORT, 1, 1);
            }
            return true;
        }
        return false;
    }
}
