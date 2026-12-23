package fr.runehollow.smp.clan;

import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Items;
import java.util.HashSet;
import java.util.Set;
import org.bukkit.attribute.Attribute;
import fr.runehollow.smp.util.Perks;
import fr.runehollow.smp.claim.ClaimModule;
import fr.runehollow.smp.teleport.Warmup;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Niveaux achetés avec la banque : home de clan, coffre commun, claims et places en plus. */
public final class ClanLevels implements Listener {

    private static final class Vault implements InventoryHolder {
        private final UUID clan;
        private final Inventory inventory;
        /** Contenu au dernier contrôle, pour savoir ce que chaque clic a changé. */
        private Map<String, Integer> known = Map.of();
        private final Map<UUID, Map<String, Integer>> moves = new HashMap<>();

        Vault(ClanLevels levels, UUID clan, int size) {
            this.clan = clan;
            this.inventory = levels.module.plugin().getServer().createInventory(this, size, Component.text("Coffre du clan"));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final ClanModule module;
    private final Map<UUID, Vault> vaults = new HashMap<>();
    private Map<UUID, ClanLevelStore.Row> rows = new HashMap<>();
    private ClanLevelStore store;
    private Warmup warmup;
    private ClaimModule claims;

    ClanLevels(ClanModule module) {
        this.module = module;
    }

    void start() throws Exception {
        store = new ClanLevelStore(module.plugin().getDataFolder().toPath().resolve("clans-niveaux.db"));
        rows = store.all();
        for (UUID clan : List.copyOf(rows.keySet())) if (module.registry().get(clan).isEmpty()) forget(clan);
        module.onGone(this::forget);
        module.plugin().getServer().getPluginManager().registerEvents(this, module.plugin());
    }

    /** Modules démarrés après les clans. */
    public void connect(Warmup warmup, ClaimModule claims) {
        this.warmup = warmup;
        this.claims = claims;
    }

    void stop() {
        for (Vault vault : List.copyOf(vaults.values())) {
            for (HumanEntity viewer : List.copyOf(vault.inventory.getViewers())) viewer.closeInventory();
            save(vault);
        }
        if (store != null) module.attempts().run(null, store::close);
    }

    private void forget(UUID clan) {
        Vault vault = vaults.remove(clan);
        if (vault != null) List.copyOf(vault.inventory.getViewers()).forEach(HumanEntity::closeInventory);
        module.attempts().run(null, () -> {
            store.delete(clan);
            rows.remove(clan);
        });
    }

    private ClanLevelStore.Row row(UUID clan) {
        return rows.getOrDefault(clan, ClanLevelStore.Row.NEW);
    }

    public int level(UUID clan) {
        return row(clan).level();
    }

    // ─── Niveau ─────────────────────────────────────────────────────────

    /** Prix pour passer au niveau suivant. */
    private long price(int level) {
        List<Long> prices = module.plugin().getConfig().getLongList("clans.prix-niveaux");
        // À part de la liste : un ancien config.yml s'arrête au niveau 10.
        if (level == ClanLevel.BLESSING - 1) return Math.max(0, module.plugin().getConfig().getLong("clans.prix-niveau-11"));
        return prices.isEmpty() ? 0 : Math.max(0, prices.get(Math.min(level, prices.size()) - 1));
    }

    void menu(Player player, Clan clan) {
        module.attempts().run(player, () -> {
            int level = level(clan.id());
            Menu menu = new Menu(36, "Niveau du clan : " + level);
            for (int each = 1; each <= ClanLevel.MAX; each++) {
                List<String> lore = new java.util.ArrayList<>(ClanLevel.gains(each));
                if (each == 1) lore.add("Le point de départ");
                if (each > level) lore.add("Prix : " + module.economy().format(price(each - 1)));
                // Une ligne de six, puis une de cinq.
                menu.set(10 + (each - 1) % 6 + (each - 1) / 6 * 9, Menu.icon(each <= level ? Material.LIME_STAINED_GLASS_PANE
                        : each == level + 1 ? Material.YELLOW_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE,
                        "Niveau " + each, lore.toArray(String[]::new)));
            }
            long bank = module.economy().store().balance(clan.id());
            if (level < ClanLevel.MAX) {
                boolean officer = clan.member(player.getUniqueId()).filter(m -> m.role().atLeast(Role.OFFICIER)).isPresent();
                menu.set(31, Menu.icon(Material.ANVIL, "Passer au niveau " + (level + 1), "Prix : " + module.economy().format(price(level)),
                        "Banque du clan : " + module.economy().format(bank), officer ? "Clique pour améliorer" : "Il faut être officier"),
                        p -> upgrade(p, clan.id(), level));
            }
            menu.open(player);
        });
    }

    private void upgrade(Player player, UUID id, int shown) {
        // Relu au clic : le grade, le clan ou le niveau ont pu changer.
        Clan clan = module.registry().of(player.getUniqueId()).filter(c -> c.id().equals(id)).orElse(null);
        if (clan == null || !clan.member(player.getUniqueId()).orElseThrow().role().atLeast(Role.OFFICIER)) {
            player.sendMessage(module.messages().get("clan-grade"));
            return;
        }
        int level = level(id);
        if (level != shown || level >= ClanLevel.MAX) {
            menu(player, clan);
            return;
        }
        long price = price(level);
        module.attempts().run(player, () -> {
            if (!module.economy().store().change(id, -price, "niveau de clan " + (level + 1))) {
                player.sendMessage(module.messages().get("clan-banque-vide", "montant", module.economy().format(price)));
                return;
            }
            ClanLevelStore.Row next = new ClanLevelStore.Row(level + 1, row(id).home(), row(id).chest());
            try {
                store.save(id, next);
            } catch (java.sql.SQLException e) {
                module.economy().store().change(id, price, "remboursement niveau de clan");
                throw e;
            }
            rows.put(id, next);
            grow(id);
            module.plugin().getServer().broadcast(module.messages().get("clan-niveau", "clan", clan.name(), "niveau", level + 1));
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1);
            menu(player, clan);
        });
    }

    /** Bénédiction du niveau 11, pour un membre qui se trouve sur un claim de son clan. */
    public List<Perks.Perk> blessing(Player player) {
        Clan clan = module.registry().of(player.getUniqueId()).orElse(null);
        if (clan == null || level(clan.id()) < ClanLevel.BLESSING || claims == null || !claims.home(player, player.getLocation())) return List.of();
        return List.of(new Perks.Perk("clan_minage", Attribute.BLOCK_BREAK_SPEED, 0.10, true),
                new Perks.Perk("clan_vitesse", Attribute.MOVEMENT_SPEED, 0.05, true));
    }

    // ─── Coffre commun ──────────────────────────────────────────────────

    void chest(Player player, Clan clan) {
        if (ClanLevel.chest(level(clan.id())) == 0) {
            player.sendMessage(module.messages().get("clan-niveau-requis", "niveau", ClanLevel.CHEST));
            return;
        }
        if (module.fighting(player)) return;
        if (!opens(player, clan)) {
            player.sendMessage(module.messages().get("clan-grade"));
            return;
        }
        module.attempts().run(player, () -> player.openInventory(vault(clan.id()).inventory));
    }

    private Vault vault(UUID clan) {
        return vaults.computeIfAbsent(clan, id -> {
            Vault vault = new Vault(this, id, ClanLevel.chest(level(id)));
            byte[] saved = row(id).chest();
            if (saved.length > 0) vault.inventory.setContents(java.util.Arrays.copyOf(ItemStack.deserializeItemsFromBytes(saved), vault.inventory.getSize()));
            vault.known = contents(vault.inventory);
            return vault;
        });
    }

    /** Le coffre a grandi : on le recharge à sa nouvelle taille. */
    private void grow(UUID clan) {
        Vault vault = vaults.get(clan);
        if (vault == null || vault.inventory.getSize() == ClanLevel.chest(level(clan))) return;
        List.copyOf(vault.inventory.getViewers()).forEach(HumanEntity::closeInventory);
        if (save(vault)) vaults.remove(clan);
    }

    private boolean save(Vault vault) {
        return module.attempts().run(null, () -> {
            ClanLevelStore.Row old = row(vault.clan);
            ClanLevelStore.Row next = new ClanLevelStore.Row(old.level(), old.home(),
                    vault.inventory.isEmpty() ? new byte[0] : ItemStack.serializeItemsAsBytes(vault.inventory.getContents()));
            store.save(vault.clan, next);
            rows.put(vault.clan, next);
        });
    }

    /** Coffre et inventaires sauvés ensemble : un crash ne peut ni perdre ni copier d'objets. */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Vault vault) || vaults.get(vault.clan) != vault) return;
        save(vault);
        if (event.getPlayer() instanceof Player player) {
            note(vault, player);
            record(vault, player);
            player.saveData();
        }
        for (HumanEntity viewer : vault.inventory.getViewers()) if (viewer instanceof Player player) player.saveData();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        guard(event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        guard(event);
    }

    /** Exclu du clan pendant qu'il regardait le coffre. */
    private void guard(InventoryInteractEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Vault vault)) return;
        HumanEntity player = event.getWhoClicked();
        Clan clan = module.registry().of(player.getUniqueId()).filter(c -> c.id().equals(vault.clan)).orElse(null);
        // Attaqué pendant qu'il regardait le coffre : trop tard pour y ranger ses affaires.
        if (clan != null && player instanceof Player viewer && !module.fighting(viewer) && opens(viewer, clan)) {
            module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> note(vault, viewer));
            return;
        }
        event.setCancelled(true);
        module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> player.closeInventory());
    }

    // ─── Droits et historique ───────────────────────────────────────────

    private boolean opens(Player player, Clan clan) {
        if (clan.member(player.getUniqueId()).filter(m -> m.role().atLeast(Role.OFFICIER)).isPresent()) return true;
        boolean[] closed = {true};
        module.attempts().run(player, () -> closed[0] = store.officersOnly(clan.id()));
        return !closed[0];
    }

    private static Map<String, Integer> contents(Inventory chest) {
        Map<String, Integer> found = new HashMap<>();
        for (ItemStack item : chest.getContents()) {
            if (item != null && !item.isEmpty()) found.merge(Items.readable(item.getType()), item.getAmount(), Integer::sum);
        }
        return found;
    }

    /** Attribue au joueur ce qui a changé depuis le contrôle précédent. */
    private static void note(Vault vault, Player player) {
        Map<String, Integer> now = contents(vault.inventory);
        Map<String, Integer> mine = vault.moves.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>());
        Set<String> items = new HashSet<>(now.keySet());
        items.addAll(vault.known.keySet());
        for (String item : items) mine.merge(item, now.getOrDefault(item, 0) - vault.known.getOrDefault(item, 0), Integer::sum);
        vault.known = now;
    }

    private void record(Vault vault, Player player) {
        Map<String, Integer> mine = vault.moves.remove(player.getUniqueId());
        if (mine == null) return;
        mine.values().removeIf(delta -> delta == 0);
        if (!mine.isEmpty()) module.attempts().run(null, () -> store.log(vault.clan, System.currentTimeMillis(), player.getName(), mine));
    }

    void history(Player player, Clan clan) {
        module.attempts().run(player, () -> {
            Menu menu = new Menu(54, "Historique du coffre");
            int slot = 0;
            for (ClanLevelStore.Move move : store.log(clan.id(), 45)) {
                menu.set(slot++, Menu.icon(move.delta() > 0 ? Material.LIME_DYE : Material.RED_DYE, move.name(),
                        (move.delta() > 0 ? "+ " : "- ") + Math.abs(move.delta()) + " x " + move.item(),
                        "Il y a " + Travel.duration(System.currentTimeMillis() - move.at())));
            }
            if (slot == 0) menu.set(22, Menu.icon(Material.BARRIER, "Aucun mouvement"));
            boolean only = store.officersOnly(clan.id());
            boolean chief = clan.member(player.getUniqueId()).filter(m -> m.role() == Role.CHEF).isPresent();
            menu.set(49, Menu.icon(only ? Material.IRON_DOOR : Material.OAK_DOOR, only ? "Coffre réservé aux officiers" : "Coffre ouvert à tous les membres",
                    chief ? "Clique pour changer" : "Le chef peut changer"), !chief ? null : p -> {
                Clan own = module.registry().of(p.getUniqueId()).filter(c -> c.id().equals(clan.id())).orElse(null);
                if (own == null || own.member(p.getUniqueId()).orElseThrow().role() != Role.CHEF) return;
                module.attempts().run(p, () -> store.officersOnly(clan.id(), !only));
                history(p, own);
            });
            menu.open(player);
        });
    }

    /** Un clan ne se dissout pas en emportant un coffre plein dans le néant. */
    boolean chestEmpty(UUID clan) {
        Vault vault = vaults.get(clan);
        return vault != null ? vault.inventory.isEmpty() : row(clan).chest().length == 0;
    }

    // ─── Home ───────────────────────────────────────────────────────────

    void setHome(Player player, Clan clan) {
        if (level(clan.id()) < ClanLevel.HOME) {
            player.sendMessage(module.messages().get("clan-niveau-requis", "niveau", ClanLevel.HOME));
            return;
        }
        Location at = player.getLocation();
        if (!claims.home(player, at)) {
            player.sendMessage(module.messages().get("clan-home-claim"));
            return;
        }
        module.attempts().run(player, () -> {
            ClanLevelStore.Row old = row(clan.id());
            ClanLevelStore.Row next = new ClanLevelStore.Row(old.level(), at.getWorld().getName() + ";" + at.getX() + ";" + at.getY() + ";"
                    + at.getZ() + ";" + at.getYaw() + ";" + at.getPitch(), old.chest());
            store.save(clan.id(), next);
            rows.put(clan.id(), next);
            module.tell(clan, module.messages().get("clan-home-defini", "joueur", player.getName()));
        });
    }

    void home(Player player, Clan clan) {
        if (row(clan.id()).home().isEmpty()) {
            player.sendMessage(module.messages().get("clan-home-aucun", "niveau", ClanLevel.HOME));
            return;
        }
        warmup.start(player, () -> {
            Location at = location(row(clan.id()).home());
            // Claim perdu depuis : on ne débarque pas chez quelqu'un d'autre.
            if (at != null && claims.home(player, at)) return at;
            player.sendMessage(module.messages().get("clan-home-perdu"));
            return null;
        }, () -> player.sendMessage(module.messages().get("home-arrive", "nom", clan.name())));
    }

    private Location location(String text) {
        String[] parts = text.split(";");
        World world = parts.length == 6 ? module.plugin().getServer().getWorld(parts[0]) : null;
        return world == null ? null : new Location(world, Double.parseDouble(parts[1]), Double.parseDouble(parts[2]),
                Double.parseDouble(parts[3]), Float.parseFloat(parts[4]), Float.parseFloat(parts[5]));
    }
}
