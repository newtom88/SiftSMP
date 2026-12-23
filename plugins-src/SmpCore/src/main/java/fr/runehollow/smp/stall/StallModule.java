package fr.runehollow.smp.stall;

import fr.runehollow.smp.claim.ClaimModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.economy.Money;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.hardcore.Soul;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Bag;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Floating;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Un coffre ou un tonneau qui vend son contenu, dans le claim de son clan : c'est le claim qui protège le stock.
 * Les membres ouvrent le coffre normalement, les autres voient le menu d'achat.
 */
public final class StallModule implements Listener, TabExecutor {

    private record Spot(String world, int x, int y, int z) {
        static Spot of(Block block) {
            return new Spot(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }

        static Spot of(StallStore.Stall stall) {
            return new Spot(stall.world(), stall.x(), stall.y(), stall.z());
        }
    }

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final ClaimModule claims;
    private final Attempts attempts;
    private final Floating floating;
    private final Map<Spot, StallStore.Stall> stalls = new HashMap<>();
    private StallStore store;

    public StallModule(HardcoreModule hardcore, EconomyModule economy, ClaimModule claims) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.claims = claims;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.floating = new Floating(hardcore.plugin(), "boutique");
    }

    public void start() throws Exception {
        store = new StallStore(plugin().getDataFolder().toPath().resolve("boutiques.db"));
        for (StallStore.Stall stall : store.all()) stalls.put(Spot.of(stall), stall);
        hardcore.onDeath(this::closeAll);
        for (Soul soul : hardcore.registry().allDead()) closeAll(soul.id());
        plugin().getServer().getPluginManager().registerEvents(this, plugin());
        Commands.register(plugin(), this, "vendre", "boutiques");
    }

    public void stop() {
        if (store != null) attempts.run(null, store::close);
    }

    // ─── Ouvrir et fermer ───────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        if (hardcore.registry().dead(player.getUniqueId()).isPresent()) return true;
        if (command.getName().equals("boutiques")) {
            list(player);
            return true;
        }
        if (args.length == 0 || args.length > 2) return false;
        Block block = player.getTargetBlockExact(5);
        if (block == null || !(block.getState(false) instanceof Container)
                || block.getType() != Material.CHEST && block.getType() != Material.BARREL && block.getType() != Material.TRAPPED_CHEST) {
            player.sendMessage(messages().get("boutique-coffre"));
            return true;
        }
        if (args[0].equalsIgnoreCase("stop")) {
            StallStore.Stall stall = stalls.get(Spot.of(block));
            if (stall == null || !stall.owner().equals(player.getUniqueId()) && !player.hasPermission("smp.admin")) {
                player.sendMessage(messages().get("boutique-pas-toi"));
            } else {
                close(stall);
                player.sendMessage(messages().get("boutique-fermee"));
            }
            return true;
        }
        create(player, block, args);
        return true;
    }

    private void create(Player player, Block block, String[] args) {
        OptionalLong price = Money.parse(args[0]);
        int amount;
        try {
            amount = args.length == 2 ? Integer.parseInt(args[1]) : 1;
        } catch (NumberFormatException e) {
            amount = 0;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (price.isEmpty() || amount < 1 || amount > 64) {
            player.sendMessage(messages().get("montant-invalide"));
            return;
        }
        if (held.isEmpty()) {
            player.sendMessage(messages().get("boutique-main"));
            return;
        }
        if (!claims.home(player, block.getLocation())) {
            player.sendMessage(messages().get("boutique-claim"));
            return;
        }
        int max = Math.max(1, plugin().getConfig().getInt("boutiques-joueurs.maximum"));
        StallStore.Stall before = stalls.get(Spot.of(block));
        if (before != null && !before.owner().equals(player.getUniqueId())) {
            player.sendMessage(messages().get("boutique-pas-toi"));
            return;
        }
        if (before == null && stalls.values().stream().filter(s -> s.owner().equals(player.getUniqueId())).count() >= max) {
            player.sendMessage(messages().get("boutique-limite", "max", max));
            return;
        }
        if (before != null) close(before);
        int count = amount;
        attempts.run(player, () -> {
            StallStore.Stall stall = store.create(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                    player.getUniqueId(), player.getName(), held.asOne().serializeAsBytes(), count, price.getAsLong());
            stalls.put(Spot.of(stall), stall);
            Location top = block.getLocation().add(0.5, 1.3, 0.5);
            floating.item(top, String.valueOf(stall.id()), held);
            floating.text(top.clone().add(0, 0.4, 0), String.valueOf(stall.id()),
                    Component.text(count + " x ", NamedTextColor.WHITE).append(held.effectiveName())
                            .append(Component.newline()).append(Component.text(economy.format(stall.price()), NamedTextColor.GOLD))
                            .append(Component.newline()).append(Component.text(player.getName(), NamedTextColor.GRAY)));
            player.sendMessage(messages().get("boutique-ouverte", "nombre", count, "objet", held.effectiveName(),
                    "montant", economy.format(stall.price())));
        });
    }

    private void close(StallStore.Stall stall) {
        attempts.run(null, () -> {
            store.delete(stall.id());
            stalls.remove(Spot.of(stall));
            World world = plugin().getServer().getWorld(stall.world());
            if (world == null) return;
            Location at = new Location(world, stall.x() + 0.5, stall.y() + 1, stall.z() + 0.5);
            // Les entités du chunk arrivent un peu après lui.
            world.getChunkAtAsync(at).thenAccept(chunk -> plugin().getServer().getScheduler().runTaskLater(plugin(),
                    () -> floating.remove(at, String.valueOf(stall.id())), 20));
        });
    }

    private void closeAll(UUID owner) {
        for (StallStore.Stall stall : List.copyOf(stalls.values())) if (stall.owner().equals(owner)) close(stall);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        StallStore.Stall stall = stalls.isEmpty() ? null : stalls.get(Spot.of(event.getBlock()));
        if (stall != null) close(stall);
    }

    // ─── Acheter ────────────────────────────────────────────────────────

    /** Les claims ont déjà refusé l'ouverture du coffre à un étranger ; ici on propose l'achat. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent event) {
        if (stalls.isEmpty() || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        StallStore.Stall stall = stalls.get(Spot.of(event.getClickedBlock()));
        Player player = event.getPlayer();
        if (stall == null || hardcore.registry().dead(player.getUniqueId()).isPresent()
                || claims.home(player, event.getClickedBlock().getLocation())) return;
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) {
            plugin().getServer().getScheduler().runTask(plugin(), () -> open(player, stall));
        }
    }

    /** Le coffre, ou null si la boutique n'est plus valable (coffre détruit, claim perdu). */
    private Inventory stock(StallStore.Stall stall) {
        if (stalls.get(Spot.of(stall)) != stall) return null;
        World world = plugin().getServer().getWorld(stall.world());
        if (world == null || !world.isChunkLoaded(stall.x() >> 4, stall.z() >> 4)) return null;
        Block block = world.getBlockAt(stall.x(), stall.y(), stall.z());
        if (block.getState(false) instanceof Container chest && claims.home(stall.owner(), block.getLocation())) return chest.getInventory();
        close(stall);
        return null;
    }

    private static int count(Inventory chest, ItemStack item) {
        int total = 0;
        for (ItemStack stack : chest.getStorageContents()) if (stack != null && stack.isSimilar(item)) total += stack.getAmount();
        return total;
    }

    private void open(Player player, StallStore.Stall stall) {
        Inventory chest = stock(stall);
        if (!player.isOnline() || chest == null) {
            player.closeInventory();
            player.sendMessage(messages().get("boutique-partie"));
            return;
        }
        ItemStack item = ItemStack.deserializeBytes(stall.item());
        Menu menu = new Menu(27, "Boutique de " + stall.name());
        ItemStack shown = item.clone();
        shown.setAmount(Math.min(stall.amount(), shown.getMaxStackSize()));
        menu.set(4, shown);
        int lots = count(chest, item) / stall.amount();
        menu.set(22, Menu.icon(Material.CHEST, "Stock : " + lots + " lot(s) de " + stall.amount()));
        int slot = 11;
        for (int wanted : new int[]{1, 4, 16}) {
            menu.set(slot, Menu.icon(lots >= wanted ? Material.LIME_WOOL : Material.GRAY_WOOL, "Acheter " + wanted * stall.amount(),
                    economy.format(wanted * stall.price())), p -> buy(p, stall, wanted));
            slot += 2;
        }
        menu.open(player);
    }

    private void buy(Player player, StallStore.Stall stall, int lots) {
        if (economy.fighting(player)) return;
        Inventory chest = stock(stall);
        if (chest == null || !player.getWorld().getName().equals(stall.world())) {
            open(player, stall);
            return;
        }
        ItemStack item = ItemStack.deserializeBytes(stall.item());
        int amount = lots * stall.amount();
        long price = lots * stall.price();
        if (count(chest, item) < amount) {
            player.sendMessage(messages().get("boutique-stock"));
            return;
        }
        if (Bag.room(player, item) < amount) {
            player.sendMessage(messages().get("inventaire-plein"));
            return;
        }
        attempts.run(player, () -> {
            if (!economy.store().transfer(player.getUniqueId(), stall.owner(), price)) {
                player.sendMessage(messages().get("pas-assez", "montant", economy.format(price)));
                return;
            }
            int left = amount;
            for (int slot = 0; slot < chest.getSize() && left > 0; slot++) {
                ItemStack stack = chest.getItem(slot);
                if (stack == null || !stack.isSimilar(item)) continue;
                int taken = Math.min(left, stack.getAmount());
                left -= taken;
                stack.setAmount(stack.getAmount() - taken);
                chest.setItem(slot, stack.isEmpty() ? null : stack);
            }
            for (int rest = amount; rest > 0; rest -= item.getMaxStackSize()) {
                ItemStack part = item.clone();
                part.setAmount(Math.min(rest, item.getMaxStackSize()));
                economy.give(player, part);
            }
            player.sendMessage(messages().get("hdv-achat", "nombre", amount, "objet", item.effectiveName(), "montant", economy.format(price)));
            Player seller = plugin().getServer().getPlayer(stall.owner());
            if (seller != null) {
                seller.sendMessage(messages().get("hdv-vendu", "joueur", player.getName(), "nombre", amount,
                        "objet", item.effectiveName(), "montant", economy.format(price)));
            }
        });
        open(player, stall);
    }

    // ─── /boutiques ─────────────────────────────────────────────────────

    private void list(Player player) {
        Menu menu = new Menu(54, "Boutiques des joueurs");
        int slot = 0;
        for (StallStore.Stall stall : stalls.values()) {
            if (slot >= 45) break;
            ItemStack icon = ItemStack.deserializeBytes(stall.item());
            ItemMeta meta = icon.getItemMeta();
            List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
            lore.addAll(Menu.lines(stall.amount() + " pour " + economy.format(stall.price()), "Vendeur : " + stall.name(),
                    "Lieu : " + stall.x() + ", " + stall.y() + ", " + stall.z() + " (" + stall.world() + ")"));
            meta.lore(lore);
            icon.setItemMeta(meta);
            menu.set(slot++, icon);
        }
        menu.set(49, Menu.icon(Material.OAK_SIGN, slot == 0 ? "Aucune boutique" : "Ouvrir une boutique",
                "Dans ton claim, regarde un coffre", "avec l'objet à vendre en main :", "/vendre [prix] [quantité]"));
        menu.open(player);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return command.getName().equals("vendre") && args.length == 1 && "stop".startsWith(args[0]) ? List.of("stop") : List.of();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }

    private Messages messages() {
        return hardcore.messages();
    }
}
