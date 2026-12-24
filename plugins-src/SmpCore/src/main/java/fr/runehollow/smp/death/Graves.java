package fr.runehollow.smp.death;

import fr.runehollow.smp.mace.MaceModule;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Floating;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Skull;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/** Une tête posée à l'endroit de la mort garde le stuff. Elle ne peut être ni cassée, ni noyée, ni explosée. */
final class Graves implements Listener {

    private record Spot(String world, int x, int y, int z) {
        static Spot of(Block block) {
            return new Spot(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }
    }

    private static final byte[] EMPTY = new byte[0];

    private final DeathModule module;
    private final Floating floating;
    private final Map<Spot, DeathStore.Grave> graves = new HashMap<>();

    Graves(DeathModule module) throws SQLException {
        this.module = module;
        this.floating = new Floating(module.plugin(), "tombe");
        for (DeathStore.Grave grave : module.store().graves()) graves.put(spot(grave), grave);
    }

    private static Spot spot(DeathStore.Grave grave) {
        return new Spot(grave.world(), grave.x(), grave.y(), grave.z());
    }

    // ─── Création ───────────────────────────────────────────────────────

    /** Après les autres modules, qui retirent par exemple les ailes de Phantom. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        if (!module.plugin().getConfig().getBoolean("tombes.actif")) return;
        Player player = event.getPlayer();
        Block block = place(player.getLocation());
        // Dans le vide, rien à quoi s'accrocher : le stuff est perdu comme dans Minecraft.
        if (block == null) return;
        List<ItemStack> items = event.getDrops().stream().filter(i -> i != null && !i.isEmpty()).toList();
        Clan clan = module.clans().registry().of(player.getUniqueId()).orElse(null);
        Player killer = player.getKiller();
        DeathStore.Grave grave;
        try {
            grave = module.store().bury(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                    player.getUniqueId(), player.getName(), clan == null ? null : clan.id(),
                    killer == null ? null : killer.getUniqueId(), System.currentTimeMillis(),
                    items.isEmpty() ? EMPTY : ItemStack.serializeItemsAsBytes(items));
        } catch (SQLException | RuntimeException e) {
            // Le stuff tombe normalement : rien n'est perdu.
            module.plugin().getLogger().log(Level.SEVERE, "Tombe de " + player.getName() + " non créée", e);
            return;
        }
        event.getDrops().clear();
        graves.put(spot(grave), grave);

        block.setType(Material.PLAYER_HEAD, false);
        if (block.getState() instanceof Skull skull) {
            skull.setPlayerProfile(player.getPlayerProfile());
            skull.update(true, false);
        }
        floating.text(block.getLocation().add(0.5, 0.9, 0.5), String.valueOf(grave.id()),
                Component.text("☠ " + player.getName(), NamedTextColor.RED)
                        .append(Component.newline()).append(Component.text(HardcoreModule.date(grave.at()), NamedTextColor.GRAY)));
        if (clan != null) {
            module.clans().tell(clan, module.messages().get("tombe-clan", "joueur", player.getName(),
                    "x", block.getX(), "y", block.getY(), "z", block.getZ(), "temps", Travel.duration(protection())));
        }
    }

    /** Le bloc d'air le plus proche, en montant d'abord : au-dessus de la lave plutôt que dedans. */
    private Block place(Location death) {
        Block air = place(death, Block::isEmpty);
        // Au fond de l'océan ou d'un lac de lave : la tête remplace le liquide.
        return air != null ? air : place(death, Block::isReplaceable);
    }

    private Block place(Location death, java.util.function.Predicate<Block> fits) {
        World world = death.getWorld();
        int bottom = world.getMinHeight() + 1;
        if (death.getY() < world.getMinHeight()) return null;
        for (int up = 0; up <= 24; up++) {
            for (int side = 0; side <= 3; side++) {
                for (int dx = -side; dx <= side; dx++) {
                    for (int dz = -side; dz <= side; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != side) continue;
                        int y = Math.max(bottom, death.getBlockY()) + up;
                        if (y >= world.getMaxHeight()) return null;
                        Block block = world.getBlockAt(death.getBlockX() + dx, y, death.getBlockZ() + dz);
                        if (fits.test(block) && !graves.containsKey(Spot.of(block))) return block;
                    }
                }
            }
        }
        return null;
    }

    private long protection() {
        return Math.max(0, module.plugin().getConfig().getLong("tombes.protection")) * 60_000;
    }

    // ─── Récupération ───────────────────────────────────────────────────

    /** Avant les claims : le clan d'un mort peut récupérer son stuff même en territoire ennemi. */
    @EventHandler(priority = EventPriority.LOW)
    public void onClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        DeathStore.Grave grave = graves.get(Spot.of(event.getClickedBlock()));
        if (grave == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND || module.ghosts().is(player)) return;
        if (grave.items().length == 0) {
            player.sendMessage(module.messages().get("tombe-vide", "joueur", grave.name(), "date", HardcoreModule.date(grave.at())));
            return;
        }
        long left = grave.at() + protection() - System.currentTimeMillis();
        if (left > 0 && !friend(player, grave)) {
            player.sendMessage(module.messages().get("tombe-protegee", "temps", Travel.duration(left)));
            return;
        }
        loot(player, grave);
    }

    /** Le mort revenu, son clan, ou celui qui l'a tué. */
    private boolean friend(Player player, DeathStore.Grave grave) {
        if (player.getUniqueId().equals(grave.owner()) || player.getUniqueId().equals(grave.killer())) return true;
        return grave.clan() != null && module.clans().registry().of(player.getUniqueId())
                .filter(c -> c.id().equals(grave.clan())).isPresent();
    }

    private void loot(Player player, DeathStore.Grave grave) {
        module.attempts().run(player, () -> {
            ItemStack[] items = ItemStack.deserializeItemsFromBytes(grave.items());
            // On vide la base d'abord : une panne ne peut pas dupliquer le stuff.
            keep(grave, EMPTY);
            List<ItemStack> rest = new ArrayList<>(player.getInventory().addItem(items).values());
            if (!rest.isEmpty()) keep(grave, ItemStack.serializeItemsAsBytes(rest));
            player.saveData();
            player.sendMessage(module.messages().get(rest.isEmpty() ? "tombe-recuperee" : "tombe-reste",
                    "joueur", grave.name(), "nombre", rest.size()));
        });
    }

    /** La tombe de cette mort-là, null si elle n'existe pas ou plus. */
    private DeathStore.Grave of(UUID owner, long diedAt) {
        return graves.values().stream().filter(g -> g.owner().equals(owner) && Math.abs(g.at() - diedAt) < 10_000).findFirst().orElse(null);
    }

    /** Pour le staff, avant de rendre les affaires d'un mort. */
    String describe(UUID owner, long diedAt) {
        DeathStore.Grave grave = of(owner, diedAt);
        if (grave == null) return "aucune";
        if (grave.items().length == 0) return "vide, ses affaires ont été prises";
        return "contient " + ItemStack.deserializeItemsFromBytes(grave.items()).length + " objet(s)";
    }

    void empty(UUID owner, long diedAt) throws SQLException {
        DeathStore.Grave grave = of(owner, diedAt);
        if (grave == null || grave.items().length == 0) return;
        // Une masse est unique : /rez ne la recopie pas, elle doit donc rester dans la tombe.
        List<ItemStack> unique = java.util.Arrays.stream(ItemStack.deserializeItemsFromBytes(grave.items())).filter(MaceModule::is).toList();
        keep(grave, unique.isEmpty() ? EMPTY : ItemStack.serializeItemsAsBytes(unique));
    }

    private void keep(DeathStore.Grave grave, byte[] items) throws SQLException {
        module.store().content(grave.id(), items);
        graves.put(spot(grave), new DeathStore.Grave(grave.id(), grave.world(), grave.x(), grave.y(), grave.z(),
                grave.owner(), grave.name(), grave.clan(), grave.killer(), grave.at(), items));
    }

    // ─── Disparition des tombes vides ───────────────────────────────────

    @EventHandler
    public void onChunk(ChunkLoadEvent event) {
        if (!graves.isEmpty()) expire(event.getChunk());
    }

    private void expire(Chunk chunk) {
        long days = module.plugin().getConfig().getLong("tombes.jours");
        if (days <= 0) return;
        long limit = System.currentTimeMillis() - days * 86_400_000;
        List<DeathStore.Grave> old = graves.values().stream().filter(g -> g.at() < limit && g.items().length == 0
                && g.x() >> 4 == chunk.getX() && g.z() >> 4 == chunk.getZ()
                && g.world().equals(chunk.getWorld().getName())).toList();
        if (old.isEmpty()) return;
        // Un peu plus tard : les entités du chunk arrivent après ses blocs.
        module.plugin().getServer().getScheduler().runTaskLater(module.plugin(), () -> {
            if (chunk.isLoaded()) old.forEach(this::remove);
        }, 60);
    }

    // ─── Nettoyage par le staff ─────────────────────────────────────────

    List<DeathStore.Grave> all() {
        return List.copyOf(graves.values());
    }

    /** Contient un objet unique sur le serveur. */
    boolean unique(DeathStore.Grave grave) {
        return grave.items().length > 0 && java.util.Arrays.stream(ItemStack.deserializeItemsFromBytes(grave.items())).anyMatch(MaceModule::is);
    }

    /** Une par une : chaque tombe demande de charger son coin de carte. "done" reçoit le nombre retiré. */
    void removeAll(List<DeathStore.Grave> list, java.util.function.IntConsumer done) {
        next(new java.util.ArrayDeque<>(list), 0, done);
    }

    private void next(java.util.ArrayDeque<DeathStore.Grave> left, int count, java.util.function.IntConsumer done) {
        DeathStore.Grave grave = left.poll();
        if (grave == null) {
            done.accept(count);
            return;
        }
        World world = module.plugin().getServer().getWorld(grave.world());
        if (world == null) {
            next(left, count, done);
            return;
        }
        var scheduler = module.plugin().getServer().getScheduler();
        world.getChunkAtAsync(grave.x() >> 4, grave.z() >> 4).whenComplete((chunk, error) -> scheduler.runTask(module.plugin(), () -> {
            if (chunk == null) {
                next(left, count, done);
                return;
            }
            chunk.addPluginChunkTicket(module.plugin());
            // Le texte est une entité : elle arrive un peu après les blocs.
            scheduler.runTaskLater(module.plugin(), () -> {
                DeathStore.Grave now = graves.get(spot(grave));
                boolean same = now != null && now.id() == grave.id();
                if (same) remove(now);
                // La suivante peut être dans le même chunk : il est repris juste après.
                chunk.removePluginChunkTicket(module.plugin());
                next(left, same && !graves.containsKey(spot(grave)) ? count + 1 : count, done);
            }, chunk.isEntitiesLoaded() ? 1 : 20);
        }));
    }

    /** Retire les têtes et textes sans tombe enregistrée, dans les endroits chargés. */
    int sweep() {
        int count = 0;
        for (World world : module.plugin().getServer().getWorlds()) {
            for (org.bukkit.entity.TextDisplay text : world.getEntitiesByClass(org.bukkit.entity.TextDisplay.class)) {
                if (floating.id(text) == null) continue;
                Block block = text.getLocation().getBlock();
                if (graves.containsKey(Spot.of(block))) continue;
                if (block.getType() == Material.PLAYER_HEAD) block.setType(Material.AIR);
                text.remove();
                count++;
            }
        }
        return count;
    }

    private void remove(DeathStore.Grave grave) {
        module.attempts().run(null, () -> {
            World world = module.plugin().getServer().getWorld(grave.world());
            if (world == null) return;
            module.store().unbury(grave.id());
            graves.remove(spot(grave));
            Block block = world.getBlockAt(grave.x(), grave.y(), grave.z());
            if (block.getType() == Material.PLAYER_HEAD) block.setType(Material.AIR);
            floating.remove(block.getLocation(), String.valueOf(grave.id()));
        });
    }

    // ─── Protection ─────────────────────────────────────────────────────

    private boolean grave(Block block) {
        return !graves.isEmpty() && graves.containsKey(Spot.of(block));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (grave(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::grave);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::grave);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (grave(event.getToBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent event) {
        if (grave(event.getBlock().getRelative(event.getDirection()))
                || event.getBlocks().stream().anyMatch(b -> grave(b) || grave(b.getRelative(event.getDirection())))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent event) {
        if (event.getBlocks().stream().anyMatch(b -> grave(b) || grave(b.getRelative(event.getDirection())))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChange(EntityChangeBlockEvent event) {
        if (grave(event.getBlock())) event.setCancelled(true);
    }
}
