package fr.runehollow.smp.mace;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.mace.MaceStore.Kind;
import fr.runehollow.smp.mace.MaceStore.Mace;
import fr.runehollow.smp.staff.StaffModule;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** Deux masses sur tout le serveur : une de Densité, une de Brèche. Chacune porte une marque ; les autres sont retirées. */
public final class MaceModule implements Listener, TabExecutor {

    private static final long DAY = 86_400_000;

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final StaffModule staff;
    private final Attempts attempts;
    private final NamespacedKey mark;
    private Map<Kind, Mace> maces = new EnumMap<>(Kind.class);
    private MaceStore store;

    public MaceModule(HardcoreModule hardcore, EconomyModule economy, StaffModule staff) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.staff = staff;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.mark = new NamespacedKey(hardcore.plugin(), "masse");
    }

    public void start() throws Exception {
        store = new MaceStore(plugin().getDataFolder().toPath().resolve("masses.db"));
        maces = store.all();
        plugin().getServer().getPluginManager().registerEvents(this, plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::scan, 100, 100);
        Commands.register(plugin(), this, "masses");
    }

    public void stop() {
        if (store != null) attempts.run(null, store::close);
    }

    private static Enchantment enchantment(Kind kind) {
        return kind == Kind.DENSITE ? Enchantment.DENSITY : Enchantment.BREACH;
    }

    private static Kind other(Kind kind) {
        return kind == Kind.DENSITE ? Kind.BRECHE : Kind.DENSITE;
    }

    private static String label(Kind kind) {
        return kind == Kind.DENSITE ? "Masse de Densité" : "Masse de Brèche";
    }

    /** Objet unique : /rez ne doit pas en refaire une copie. */
    public static boolean is(ItemStack item) {
        return item != null && item.getType() == Material.MACE;
    }

    /** La sorte de cette masse, null si elle n'est pas l'une des deux reconnues. */
    private Kind kind(ItemStack item) {
        String id = is(item) && item.hasItemMeta() ? item.getItemMeta().getPersistentDataContainer().get(mark, PersistentDataType.STRING) : null;
        if (id == null) return null;
        return maces.values().stream().filter(m -> m.id().equals(id)).map(Mace::kind).findFirst().orElse(null);
    }

    private Kind free() {
        for (Kind kind : Kind.values()) if (!maces.containsKey(kind)) return kind;
        return null;
    }

    // ─── Forger ─────────────────────────────────────────────────────────

    /** Enregistre la masse avant qu'elle existe. false si l'enregistrement échoue. */
    private boolean register(Kind kind, ItemStack item, Player owner) {
        Mace mace = new Mace(kind, UUID.randomUUID().toString(), owner.getName(), System.currentTimeMillis());
        if (!attempts.run(owner, () -> store.save(mace))) return false;
        maces.put(kind, mace);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(mark, PersistentDataType.STRING, mace.id());
        meta.removeEnchant(enchantment(other(kind)));
        if (!meta.hasEnchant(enchantment(kind))) meta.addEnchant(enchantment(kind), 1, true);
        meta.itemName(Component.text(label(kind), NamedTextColor.GOLD));
        meta.lore(List.of(Component.text("Unique sur le serveur", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        item.setItemMeta(meta);
        plugin().getServer().broadcast(messages().get("masse-forgee", "joueur", owner.getName(), "masse", label(kind)));
        for (Player player : plugin().getServer().getOnlinePlayers()) player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 0.6f);
        return true;
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent event) {
        if (is(event.getInventory().getResult()) && free() == null) event.getInventory().setResult(null);
    }

    /** Fabriquée à la main plutôt que par Minecraft : un clic groupé en ferait plusieurs. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!is(event.getRecipe().getResult())) return;
        event.setCancelled(true);
        Kind kind = free();
        if (kind == null || !(event.getWhoClicked() instanceof Player player)) return;
        ItemStack mace = new ItemStack(Material.MACE);
        if (!register(kind, mace, player)) return;
        ItemStack[] matrix = event.getInventory().getMatrix();
        for (int i = 0; i < matrix.length; i++) {
            if (matrix[i] == null || matrix[i].isEmpty()) continue;
            matrix[i] = matrix[i].getAmount() > 1 ? matrix[i].asQuantity(matrix[i].getAmount() - 1) : null;
        }
        event.getInventory().setMatrix(matrix);
        economy.deliver(player, mace);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        if (is(event.getResult())) event.setCancelled(true);
    }

    // ─── Un seul des deux enchantements ─────────────────────────────────

    @EventHandler(ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        Kind kind = kind(event.getItem());
        if (kind != null) event.getEnchantsToAdd().remove(enchantment(other(kind)));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvil(PrepareAnvilEvent event) {
        ItemStack result = event.getResult();
        if (!is(result)) return;
        Kind kind = kind(event.getInventory().getFirstItem());
        // Fusionner les deux masses en ferait disparaître une.
        if (kind == null || is(event.getInventory().getSecondItem()) || !result.containsEnchantment(enchantment(kind))
                || result.containsEnchantment(enchantment(other(kind)))) event.setResult(null);
    }

    @EventHandler
    public void onGrind(PrepareGrindstoneEvent event) {
        if (is(event.getResult())) event.setResult(null);
    }

    // ─── Perte ──────────────────────────────────────────────────────────

    /** Au sol, elle ne disparaît ni avec le temps, ni dans la lave. Seul le vide la détruit. */
    @EventHandler(ignoreCancelled = true)
    public void onDrop(ItemSpawnEvent event) {
        if (kind(event.getEntity().getItemStack()) == null) return;
        event.getEntity().setUnlimitedLifetime(true);
        event.getEntity().setInvulnerable(true);
    }

    @EventHandler
    public void onRemove(EntityRemoveEvent event) {
        if (!(event.getEntity() instanceof Item item) || !is(item.getItemStack())) return;
        switch (event.getCause()) {
            case OUT_OF_WORLD, DESPAWN, DEATH, DISCARD -> lose(kind(item.getItemStack()));
            default -> { }
        }
    }

    @EventHandler
    public void onBreak(PlayerItemBreakEvent event) {
        lose(kind(event.getBrokenItem()));
    }

    private void lose(Kind kind) {
        if (kind == null) return;
        if (attempts.run(null, () -> store.free(kind))) {
            maces.remove(kind);
            plugin().getServer().broadcast(messages().get("masse-perdue", "masse", label(kind)));
        }
    }

    // ─── Contrôle ───────────────────────────────────────────────────────

    /** Suit les deux masses, et retire toutes les autres : anciennes, données ou dupliquées. */
    private void scan() {
        Set<String> seen = new HashSet<>();
        for (Player player : plugin().getServer().getOnlinePlayers()) {
            check(player, player.getInventory(), seen);
            check(player, player.getEnderChest(), seen);
        }
        long limit = Math.max(1, plugin().getConfig().getLong("masses.absence-jours")) * DAY;
        for (Mace mace : List.copyOf(maces.values())) if (System.currentTimeMillis() - mace.seen() > limit) lose(mace.kind());
    }

    private void check(Player player, Inventory inventory, Set<String> seen) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (!is(item)) continue;
            Kind kind = kind(item);
            if (kind != null && item.getAmount() == 1 && seen.add(maces.get(kind).id())) {
                follow(maces.get(kind), player);
                continue;
            }
            if (kind == null && free() != null && item.getAmount() == 1) {
                // Forgée avant cette règle : la première trouvée devient l'une des deux.
                if (register(free(), item, player)) inventory.setItem(slot, item);
                continue;
            }
            inventory.setItem(slot, null);
            if (kind != null) {
                staff.tell(messages().get("staff-masse", "joueur", player.getName(), "masse", label(kind)));
                continue;
            }
            economy.deliver(player, new ItemStack(Material.HEAVY_CORE, item.getAmount()));
            player.sendMessage(messages().get("masse-retiree"));
        }
    }

    private void follow(Mace mace, Player player) {
        long now = System.currentTimeMillis();
        // Une écriture par heure suffit, sauf si elle change de mains.
        if (mace.holder().equals(player.getName()) && now - mace.seen() < 3_600_000) return;
        Mace next = new Mace(mace.kind(), mace.id(), player.getName(), now);
        if (attempts.run(null, () -> store.save(next))) maces.put(mace.kind(), next);
    }

    // ─── /masses ────────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 2 && args[0].equalsIgnoreCase("liberer") && sender.hasPermission("smp.admin")) {
            try {
                lose(Kind.valueOf(args[1].toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return false;
            }
            return true;
        }
        if (args.length > 0) return false;
        for (Kind kind : Kind.values()) {
            Mace mace = maces.get(kind);
            sender.sendMessage(mace == null ? messages().get("masse-libre", "masse", label(kind))
                    : messages().get("masse-tenue", "masse", label(kind), "joueur", mace.holder(),
                    "temps", Travel.duration(System.currentTimeMillis() - mace.seen())));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("smp.admin")) return List.of();
        Stream<String> options = args.length == 1 ? Stream.of("liberer") : args.length == 2 ? Stream.of("densite", "breche") : Stream.empty();
        return options.filter(o -> o.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }

    private Messages messages() {
        return hardcore.messages();
    }
}
