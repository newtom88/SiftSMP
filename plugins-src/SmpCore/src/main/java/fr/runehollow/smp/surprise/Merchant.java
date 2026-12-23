package fr.runehollow.smp.surprise;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Un marchand passe près du spawn avec quelques objets rares, en quantité limitée pour tout le serveur. */
final class Merchant implements Surprise, Listener {

    private static final int STAY = 15 * 60;

    private static final class Ware {
        final Material material;
        final int amount;
        final long price;
        int stock;

        Ware(Material material, int amount, long price, int stock) {
            this.material = material;
            this.amount = amount;
            this.price = price;
            this.stock = stock;
        }
    }

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final List<Ware> wares = new ArrayList<>();
    private WanderingTrader trader;

    Merchant(HardcoreModule hardcore, EconomyModule economy) {
        this.hardcore = hardcore;
        this.economy = economy;
    }

    @Override
    public String label() {
        return "Marchand ambulant";
    }

    /** "OBJET quantité prix stock" */
    private void load() {
        List<Ware> all = new ArrayList<>();
        for (String line : hardcore.plugin().getConfig().getStringList("surprises.marchand")) {
            String[] parts = line.trim().split("\\s+");
            try {
                Material material = Material.getMaterial(parts[0]);
                if (material == null || parts.length != 4) throw new IllegalArgumentException();
                all.add(new Ware(material, Math.clamp(Integer.parseInt(parts[1]), 1, 64), Math.max(1, Long.parseLong(parts[2])), Math.max(1, Integer.parseInt(parts[3]))));
            } catch (RuntimeException e) {
                hardcore.plugin().getLogger().warning("config.yml, surprises.marchand : ligne invalide " + line);
            }
        }
        Collections.shuffle(all);
        wares.clear();
        wares.addAll(all.subList(0, Math.min(5, all.size())));
    }

    @Override
    public void begin(Consumer<Boolean> ready) {
        World world = SpotFinder.world(World.Environment.NORMAL);
        load();
        if (world == null || wares.isEmpty()) {
            ready.accept(false);
            return;
        }
        world.getChunkAtAsync(world.getSpawnLocation()).thenAccept(chunk -> {
            Location at = SafeSpot.find(chunk);
            if (at == null) at = world.getSpawnLocation();
            chunk.addPluginChunkTicket(hardcore.plugin());
            trader = world.spawn(at, WanderingTrader.class, t -> {
                t.setPersistent(false);
                t.setRemoveWhenFarAway(false);
                t.setAI(false);
                t.setInvulnerable(true);
                t.customName(Component.text("Marchand ambulant", NamedTextColor.GOLD));
                t.setCustomNameVisible(true);
                t.setDespawnDelay(0);
            });
            hardcore.plugin().getServer().broadcast(hardcore.messages().get("marchand-arrive", "x", at.getBlockX(), "z", at.getBlockZ(), "minutes", STAY / 60));
            ready.accept(true);
        });
    }

    @Override
    public boolean tick(int second) {
        boolean soldOut = wares.stream().allMatch(w -> w.stock == 0);
        if (trader != null && trader.isValid() && second < STAY && !soldOut) return true;
        hardcore.plugin().getServer().broadcast(hardcore.messages().get("marchand-parti"));
        return false;
    }

    @Override
    public String place() {
        return trader == null ? "?" : trader.getLocation().getBlockX() + ", " + trader.getLocation().getBlockZ();
    }

    @Override
    public void end() {
        if (trader != null) {
            trader.getLocation().getChunk().removePluginChunkTicket(hardcore.plugin());
            trader.remove();
        }
        trader = null;
    }

    // Pas de ignoreCancelled : la zone du spawn ou la race Zombie refusent les échanges ordinaires, pas celui-ci.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(PlayerInteractEntityEvent event) {
        if (trader == null || !event.getRightClicked().equals(trader)) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        hardcore.plugin().getServer().getScheduler().runTask(hardcore.plugin(), () -> {
            if (allowed(player)) open(player);
        });
    }

    private boolean allowed(Player player) {
        return player.isOnline() && !player.isDead() && player.getGameMode() == GameMode.SURVIVAL && !Hidden.onDuty(player)
                && hardcore.registry().dead(player.getUniqueId()).isEmpty();
    }

    private void open(Player player) {
        economy.attempt(player, () -> {
            Menu menu = new Menu(27, "Marchand ambulant");
            menu.set(4, Menu.icon(Material.GOLD_INGOT, "Ton argent : " + economy.format(economy.store().balance(player.getUniqueId()))));
            int slot = 11;
            for (Ware ware : wares) {
                ItemStack shown = Menu.icon(ware.material, null, "Prix : " + economy.format(ware.price),
                        ware.stock == 0 ? "Épuisé" : "Il en reste : " + ware.stock + " pour tout le serveur", "Clique pour acheter");
                shown.setAmount(Math.min(ware.amount, shown.getMaxStackSize()));
                menu.set(slot++, shown, ware.stock == 0 ? null : p -> buy(p, ware));
            }
            menu.open(player);
        });
    }

    private void buy(Player player, Ware ware) {
        if (trader == null || !allowed(player) || ware.stock == 0) {
            player.closeInventory();
            return;
        }
        economy.attempt(player, () -> {
            if (!economy.store().change(player.getUniqueId(), -ware.price, "marchand " + ware.material)) {
                player.sendMessage(hardcore.messages().get("pas-assez", "montant", economy.format(ware.price)));
                return;
            }
            ware.stock--;
            int stack = ware.material.getMaxStackSize();
            for (int left = ware.amount; left > 0; left -= stack) economy.deliver(player, new ItemStack(ware.material, Math.min(left, stack)));
            player.playSound(player.getLocation(), Sound.ENTITY_WANDERING_TRADER_YES, 1, 1);
            open(player);
        });
    }
}
