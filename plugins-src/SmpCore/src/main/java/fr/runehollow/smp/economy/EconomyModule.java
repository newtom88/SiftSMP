package fr.runehollow.smp.economy;

import java.util.function.Function;
import java.util.Collection;
import java.util.Map;
import java.util.HashMap;
import org.bukkit.Material;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.hardcore.Soul;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Messages;
import org.bukkit.GameMode;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Monnaie, boutique et hôtel de vente. */
public final class EconomyModule implements Listener {

    private final JavaPlugin plugin;
    private final HardcoreModule hardcore;
    private final Messages messages;
    private final Attempts attempts;
    private final List<SaleHook> saleHooks = new ArrayList<>();
    private final VillagerGoods goods = new VillagerGoods();
    private final Map<UUID, Long> warned = new HashMap<>();
    private Function<UUID, Collection<UUID>> partners = List::of;
    private Suspicion suspicion = (player, material, count) -> { };
    private EconomyStore store;
    private Shop shop;
    private Market market;

    public EconomyModule(JavaPlugin plugin, HardcoreModule hardcore) {
        this.plugin = plugin;
        this.hardcore = hardcore;
        this.messages = hardcore.messages();
        this.attempts = new Attempts(plugin, messages);
    }

    /** Ventes réussies : "BOUTIQUE" (objets vendus) ou "HDV" (annonce publiée). */
    @FunctionalInterface
    public interface SaleHook {
        void sold(Player player, String place, int count);
    }

    public void onSale(SaleHook hook) {
        saleHooks.add(hook);
    }

    void sold(Player player, String place, int count) {
        saleHooks.forEach(hook -> hook.sold(player, place, count));
    }

    /** Quelqu'un essaie de revendre des objets achetés à un villageois. */
    @FunctionalInterface
    public interface Suspicion {
        void raise(Player player, Material material, int count);
    }

    public void onSuspicion(Suspicion action) {
        suspicion = action;
    }

    /** Joueurs dont les achats comptent ensemble : le vendeur et son clan. */
    public void partners(Function<UUID, Collection<UUID>> group) {
        partners = group;
    }

    /** Un échange avec un villageois vient d'avoir lieu. */
    public void boughtFromVillager(Player player, ItemStack item) {
        // Seulement ce que la boutique rachète : le reste ne peut pas créer d'argent.
        boolean sold = shop.categories().stream().flatMap(c -> c.offers().stream()).anyMatch(o -> o.sell() > 0 && o.material() == item.getType());
        if (sold) goods.add(player.getUniqueId(), item.getType(), item.getAmount(), Market.currentHour());
    }

    /** Objets que la boutique ne rachète pas à ce joueur pour l'instant. */
    int fromVillagers(Player player, Material material) {
        return goods.recent(partners.apply(player.getUniqueId()), material, Market.currentHour());
    }

    /** Une alerte par joueur et par heure. */
    void suspect(Player player, Material material, int count) {
        long hour = Market.currentHour();
        if (count >= plugin.getConfig().getInt("economie.alerte-villageois") && !Long.valueOf(hour).equals(warned.put(player.getUniqueId(), hour))) {
            suspicion.raise(player, material, count);
        }
    }

    private void flushGoods() {
        attempt(null, () -> store.goods(goods.drain(Market.currentHour()), Market.currentHour()));
    }

    public void start() throws Exception {
        store = new EconomyStore(plugin.getDataFolder().toPath().resolve("economie.db"));
        hardcore.onDeath(this::wipe);
        // Rattrape une coupure survenue entre l'enregistrement d'une mort et l'effacement.
        for (Soul soul : hardcore.registry().allDead()) store.wipe(soul.id());
        store.expire(System.currentTimeMillis());
        goods.load(store.goods(Market.currentHour()));
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::flushGoods, 600, 600);
        shop = Shop.load(plugin);
        market = new Market(plugin, store);

        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> attempt(null, () -> store.expire(System.currentTimeMillis())), 1200, 1200);

        plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> attempt(null, () -> market.tick(shop)), 20, 20);

        // Nouvelles promotions à minuit.
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!shop.fresh()) reloadShop();
        }, 1200, 1200);

        EconomyCommands commands = new EconomyCommands(this, new ShopMenu(this), new AuctionMenu(this));
        for (String name : new String[]{"money", "pay", "baltop", "shop", "hdv", "eco"}) {
            var command = plugin.getCommand(name);
            if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : " + name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
    }

    public void stop() {
        if (store == null) return;
        flushGoods();
        attempt(null, store::close);
    }

    private void wipe(UUID id) {
        attempt(null, () -> store.wipe(id));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        attempt(player, () -> {
            store.open(player.getUniqueId(), player.getName(),
                    Math.max(0, plugin.getConfig().getLong("economie.argent-de-depart")));
            int waiting = store.mail(player.getUniqueId()).size();
            if (waiting > 0) player.sendMessage(messages.get("hdv-courrier", "nombre", waiting));
        });
    }

    public boolean attempt(CommandSender who, Attempts.Action action) {
        return attempts.run(who, action);
    }

    /** En créatif, les objets sont gratuits : on interdit de les transformer en argent. */
    public boolean blockedCreative(Player player) {
        if (player.getGameMode() != GameMode.CREATIVE) return false;
        player.sendMessage(messages.get("creatif"));
        return true;
    }

    boolean dead(Player player) {
        return hardcore.registry().dead(player.getUniqueId()).isPresent();
    }

    /** true, avec un message, si le joueur est en combat. */
    public boolean fighting(Player player) {
        return hardcore.combat().refuses(player);
    }

    /** Donne un objet ; ce qui ne rentre pas tombe aux pieds du joueur plutôt que de disparaître. */
    public void give(Player player, ItemStack item) {
        for (ItemStack rest : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItem(player.getLocation(), rest);
        }
    }

    /** Récompense : ce qui ne rentre pas attend dans /hdv, jamais par terre près de la lave. */
    public void deliver(Player player, ItemStack item) {
        for (ItemStack rest : player.getInventory().addItem(item).values()) {
            if (attempt(player, () -> store.sendMail(player.getUniqueId(), rest.serializeAsBytes()))) {
                player.sendMessage(messages.get("hdv-courrier", "nombre", 1));
            }
        }
    }

    public String format(long amount) {
        return Money.format(amount, symbol());
    }

    public String formatUnit(long thousandths) {
        return Money.formatUnit(thousandths, symbol());
    }

    private String symbol() {
        String symbol = plugin.getConfig().getString("economie.symbole");
        return symbol == null ? "$" : symbol;
    }

    public void reloadShop() {
        shop = Shop.load(plugin);
    }

    public JavaPlugin plugin() {
        return plugin;
    }

    public Messages messages() {
        return messages;
    }

    public EconomyStore store() {
        return store;
    }

    public Market market() {
        return market;
    }

    public Shop shop() {
        return shop;
    }
}
