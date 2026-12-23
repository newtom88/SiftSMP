package fr.runehollow.smp.world;

import fr.runehollow.smp.util.Sheltered;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.Listener;
import org.bukkit.event.EventPriority;
import org.bukkit.event.EventHandler;
import org.bukkit.entity.Pillager;
import org.bukkit.entity.Vindicator;
import org.bukkit.NamespacedKey;
import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.util.Squad;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Floating;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Un coffre rare tombe à un endroit annoncé à tous. Le premier arrivé se sert. */
final class Airdrop implements Listener {

    /** "poids" : chance relative d'être tiré. */
    record Loot(Material material, int min, int max, int weight) {

        /** "DIAMOND 2-5 10", ou null si la ligne est fausse. */
        static Loot parse(String line) {
            String[] parts = line.trim().split("\\s+");
            Material material = parts.length == 3 ? Material.matchMaterial(parts[0]) : null;
            if (material == null || !material.isItem()) return null;
            try {
                String[] range = parts[1].split("-");
                int min = Integer.parseInt(range[0]);
                int max = Integer.parseInt(range[range.length - 1]);
                int weight = Integer.parseInt(parts[2]);
                return min < 1 || max < min || max > 64 || weight < 1 ? null : new Loot(material, min, max, weight);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    private static final String TAG = "largage";

    private final HardcoreModule hardcore;
    private final Floating floating;
    private long next;
    /** Lieu annoncé ou coffre posé ; null si rien n'est en cours. */
    private Location spot;
    private long landsAt;
    private long gone;
    /** Monstres à vaincre avant d'ouvrir le coffre. null s'il n'y en a plus. */
    private Squad guards;
    private boolean searching;

    Airdrop(HardcoreModule hardcore) {
        this.hardcore = hardcore;
        this.floating = new Floating(hardcore.plugin(), TAG);
        schedule();
    }

    private long minutes(String key) {
        return Math.max(1, hardcore.plugin().getConfig().getLong("largage." + key)) * 60_000;
    }

    private void schedule() {
        next = System.currentTimeMillis() + minutes("intervalle");
    }

    /** Texte du tableau, ou null. */
    String status() {
        if (spot == null) return null;
        long left = landsAt - System.currentTimeMillis();
        String place = spot.getBlockX() + ", " + spot.getBlockZ();
        return left > 0 ? place + " (" + Travel.duration(left) + ")" : place;
    }

    /** Appelé chaque seconde. */
    void tick() {
        long now = System.currentTimeMillis();
        if (spot == null) {
            if (now < next || searching) return;
            schedule();
            boolean enough = hardcore.plugin().getServer().getOnlinePlayers().stream()
                    .filter(p -> hardcore.registry().dead(p.getUniqueId()).isEmpty()).count()
                    >= hardcore.plugin().getConfig().getInt("largage.joueurs-min");
            if (enough && hardcore.plugin().getConfig().getBoolean("largage.actif")) launch();
            return;
        }
        if (landsAt > 0 && now >= landsAt) land();
        else if (landsAt == 0) watch(now);
    }

    /** Retourne false si un largage est déjà en cours. */
    boolean launch() {
        World world = SpotFinder.world(World.Environment.NORMAL);
        if (spot != null || searching || world == null) return false;
        searching = true;
        int radius = Math.max(100, hardcore.plugin().getConfig().getInt("largage.rayon"));
        SpotFinder.search(world, Math.min(100, radius - 1), radius, 40, SafeSpot::find, found -> {
            searching = false;
            if (found == null) return;
            spot = found.getBlock().getLocation();
            landsAt = System.currentTimeMillis() + minutes("annonce");
            hardcore.plugin().getServer().broadcast(hardcore.messages().get("largage-annonce", "x", spot.getBlockX(),
                    "z", spot.getBlockZ(), "temps", Travel.duration(minutes("annonce"))));
            for (Player player : hardcore.plugin().getServer().getOnlinePlayers()) {
                player.playSound(player.getLocation(), Sound.BLOCK_BELL_USE, 1, 0.8f);
            }
        });
        return true;
    }

    private void land() {
        landsAt = 0;
        World world = spot.getWorld();
        world.getChunkAtAsync(spot).thenAccept(chunk -> {
            // Quelqu'un a pu construire ou protéger l'endroit pendant l'attente.
            Block block = spot.getBlock();
            while (!block.isPassable() && block.getY() < world.getMaxHeight() - 1) block = block.getRelative(0, 1, 0);
            if (SpotFinder.avoided(chunk)) {
                spot = null;
                launch();
                return;
            }
            spot = block.getLocation();
            chunk.addPluginChunkTicket(hardcore.plugin());
            block.setType(Material.CHEST);
            if (block.getState() instanceof Chest chest) fill(chest.getBlockInventory());
            gone = System.currentTimeMillis() + minutes("duree");
            Location top = spot.clone().add(0.5, 1.6, 0.5);
            floating.text(top, TAG, hardcore.messages().get("largage-texte"));
            guard();
            world.strikeLightningEffect(spot);
            hardcore.plugin().getServer().broadcast(hardcore.messages().get("largage-arrive",
                    "x", spot.getBlockX(), "y", spot.getBlockY(), "z", spot.getBlockZ()));
        });
    }

    private void guard() {
        int count = Math.clamp(hardcore.plugin().getConfig().getInt("largage.gardes"), 0, 20);
        if (count == 0) return;
        guards = new Squad(new NamespacedKey(hardcore.plugin(), "garde_largage"), spot.clone().add(0.5, 0, 0.5), 20);
        for (int i = 1; i < count; i++) {
            if (i % 2 == 0) guards.add(Vindicator.class, null, 0, 1);
            else guards.add(Pillager.class, null, 0, 1);
        }
        guards.add(Vindicator.class, "Chef des pillards", 70, 1.3);
        if (guards.size() == 0) guards = null;
    }

    /** Le premier arrivé se sert, mais seulement s'il risque quelque chose. */
    @EventHandler(priority = EventPriority.LOW)
    public void onSheltered(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || spot == null || gone == 0 || !event.getClickedBlock().getLocation().equals(spot)
                || !Sheltered.is(event.getPlayer())) return;
        event.setCancelled(true);
        ActionBar.show(event.getPlayer(), hardcore.messages().get("debutant-zone"));
    }

    private boolean locked(Block block) {
        return guards != null && spot != null && gone > 0 && block.getLocation().equals(spot);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onOpen(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || !event.getAction().isRightClick() || !locked(event.getClickedBlock())) return;
        event.setCancelled(true);
        ActionBar.show(event.getPlayer(), hardcore.messages().get("largage-garde", "nombre", guards.size()));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (spot != null && gone > 0 && event.getBlock().getLocation().equals(spot) && Sheltered.is(event.getPlayer())) {
            event.setCancelled(true);
            return;
        }
        if (!locked(event.getBlock())) return;
        event.setCancelled(true);
        ActionBar.show(event.getPlayer(), hardcore.messages().get("largage-garde", "nombre", guards.size()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::locked);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::locked);
    }

    /** Un entonnoir ou un wagonnet viderait le coffre sans combattre. */
    @EventHandler(ignoreCancelled = true)
    public void onMove(InventoryMoveItemEvent event) {
        Location from = guards == null ? null : event.getSource().getLocation();
        if (from != null && locked(from.getBlock())) event.setCancelled(true);
    }

    @EventHandler
    public void onGuardDeath(EntityDeathEvent event) {
        if (guards != null) guards.died(event.getEntity(), event.getEntity().getKiller());
    }

    private void fill(Inventory chest) {
        List<Loot> loots = new ArrayList<>();
        for (String line : hardcore.plugin().getConfig().getStringList("largage.butin")) {
            Loot loot = Loot.parse(line);
            if (loot == null) hardcore.plugin().getLogger().warning("config.yml, largage.butin : ligne invalide " + line);
            else loots.add(loot);
        }
        if (loots.isEmpty()) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int total = loots.stream().mapToInt(Loot::weight).sum();
        int rolls = Math.clamp(hardcore.plugin().getConfig().getInt("largage.tirages"), 1, 27);
        List<Integer> slots = new ArrayList<>(java.util.stream.IntStream.range(0, chest.getSize()).boxed().toList());
        java.util.Collections.shuffle(slots);
        for (int i = 0; i < Math.min(rolls, slots.size()); i++) {
            int pick = random.nextInt(total);
            for (Loot loot : loots) {
                pick -= loot.weight();
                if (pick >= 0) continue;
                int amount = Math.min(random.nextInt(loot.min(), loot.max() + 1), loot.material().getMaxStackSize());
                chest.setItem(slots.get(i), new ItemStack(loot.material(), amount));
                break;
            }
        }
    }

    /** Colonne de fumée visible de loin, puis disparition une fois vidé ou trop vieux. */
    private void watch(long now) {
        if (gone == 0) return;
        World world = spot.getWorld();
        if (guards != null && guards.tick() == 0) {
            guards = null;
            hardcore.plugin().getServer().broadcast(hardcore.messages().get("largage-ouvert", "x", spot.getBlockX(), "z", spot.getBlockZ()));
        }
        boolean empty = !(spot.getBlock().getState(false) instanceof Chest chest) || chest.getBlockInventory().isEmpty();
        if (empty || now >= gone) {
            clear();
            hardcore.plugin().getServer().broadcast(hardcore.messages().get(empty ? "largage-vide" : "largage-expire"));
            return;
        }
        for (int up = 2; up < 40; up += 2) {
            world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, spot.clone().add(0.5, up, 0.5), 1, 0.1, 0.5, 0.1, 0.01, null, true);
        }
    }

    /** Aussi à l'arrêt du serveur : le coffre ne reste pas dans le monde. */
    void clear() {
        if (guards != null) guards.clear();
        guards = null;
        if (spot != null && gone > 0) {
            if (spot.getBlock().getState(false) instanceof Chest chest) {
                chest.getBlockInventory().clear();
                spot.getBlock().setType(Material.AIR);
            }
            floating.remove(spot, TAG);
            spot.getChunk().removePluginChunkTicket(hardcore.plugin());
        }
        spot = null;
        landsAt = 0;
        gone = 0;
        schedule();
    }
}
