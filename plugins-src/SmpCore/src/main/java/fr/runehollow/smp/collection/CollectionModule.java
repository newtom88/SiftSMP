package fr.runehollow.smp.collection;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Bag;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Perks;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Livrer chaque objet d'une collection donne un bonus permanent, gardé même après la mort. */
public final class CollectionModule implements TabExecutor {

    /** "bonus" null si collections.yml est mal rempli : la collection rapporte alors seulement de l'argent. */
    private record Collection(String key, String name, Material icon, Map<Material, Integer> items, long money,
                              Perks.Perk bonus, String text) {
    }

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final Attempts attempts;
    private final Perks perks;
    private final List<Collection> collections = new ArrayList<>();
    private Map<UUID, Map<String, Integer>> given = new HashMap<>();
    private CollectionStore store;

    public CollectionModule(HardcoreModule hardcore, EconomyModule economy, Perks perks) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.perks = perks;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
    }

    public void start() throws Exception {
        JavaPlugin plugin = hardcore.plugin();
        store = new CollectionStore(plugin.getDataFolder().toPath().resolve("collections.db"));
        given = store.all();
        load(plugin);
        perks.source(this::bonuses);
        Commands.register(plugin, this, "collections");
    }

    public void stop() {
        if (store != null) attempts.run(null, store::close);
    }

    private void load(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), "collections.yml");
        if (!file.exists()) plugin.saveResource("collections.yml", false);
        ConfigurationSection root = YamlConfiguration.loadConfiguration(file).getConfigurationSection("collections");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(key);
            ConfigurationSection items = section == null ? null : section.getConfigurationSection("objets");
            if (items == null) continue;
            Map<Material, Integer> wanted = new LinkedHashMap<>();
            for (String name : items.getKeys(false)) {
                Material material = Material.matchMaterial(name);
                if (material == null || !material.isItem() || items.getInt(name) < 1) {
                    plugin.getLogger().warning("collections.yml : objet inconnu " + name + " dans " + key);
                } else wanted.put(material, items.getInt(name));
            }
            Attribute attribute = Perks.attribute(section.getString("bonus.attribut"));
            if (attribute == null) plugin.getLogger().warning("collections.yml : attribut inconnu dans " + key);
            Material icon = Material.matchMaterial(section.getString("icone", "CHEST"));
            collections.add(new Collection(key, section.getString("nom", key), icon == null ? Material.CHEST : icon, wanted,
                    Math.max(0, section.getLong("argent")), attribute == null ? null : new Perks.Perk("collection_" + key, attribute,
                    section.getDouble("bonus.valeur"), section.getBoolean("bonus.pourcent")), section.getString("bonus.texte", "")));
        }
    }

    // ─── Avancement ─────────────────────────────────────────────────────

    private int amount(UUID player, Material item) {
        return given.getOrDefault(player, Map.of()).getOrDefault(item.name(), 0);
    }

    private long done(UUID player, Collection collection) {
        return collection.items().entrySet().stream().filter(e -> amount(player, e.getKey()) >= e.getValue()).count();
    }

    private boolean complete(UUID player, Collection collection) {
        return !collection.items().isEmpty() && done(player, collection) == collection.items().size();
    }

    private List<Perks.Perk> bonuses(Player player) {
        if (!given.containsKey(player.getUniqueId()) || hardcore.registry().dead(player.getUniqueId()).isPresent()) return List.of();
        return collections.stream().filter(c -> c.bonus() != null && complete(player.getUniqueId(), c)).map(Collection::bonus).toList();
    }

    /** Objets terminés par ce joueur, toutes collections confondues. */
    public long score(UUID player) {
        return collections.stream().mapToLong(c -> done(player, c)).sum();
    }

    /** Joueur -> nombre d'objets terminés, du meilleur au moins bon. */
    public List<Map.Entry<UUID, Long>> top(int limit) {
        Map<UUID, Long> totals = new HashMap<>();
        for (UUID id : given.keySet()) totals.put(id, collections.stream().mapToLong(c -> done(id, c)).sum());
        return totals.entrySet().stream().filter(e -> e.getValue() > 0)
                .sorted(Map.Entry.<UUID, Long>comparingByValue().reversed()).limit(limit).toList();
    }

    // ─── Menus ──────────────────────────────────────────────────────────

    private void open(Player player) {
        Menu menu = new Menu(36, "Collections");
        int index = 0;
        for (Collection collection : collections) {
            if (index >= 14) break;
            boolean complete = complete(player.getUniqueId(), collection);
            long done = done(player.getUniqueId(), collection);
            menu.set(10 + index % 7 + index / 7 * 9, Menu.icon(collection.icon(), collection.name(),
                    Menu.bar(done, collection.items().size()), done + " sur " + collection.items().size() + " objets",
                    (complete ? "Bonus actif : " : "Bonus permanent : ") + collection.text(),
                    complete ? "Collection terminée !" : "Clique pour livrer"), p -> show(p, collection));
            index++;
        }
        menu.open(player);
    }

    private void show(Player player, Collection collection) {
        Menu menu = new Menu(54, collection.name());
        int slot = 0;
        for (Map.Entry<Material, Integer> entry : collection.items().entrySet()) {
            if (slot >= 45) break;
            int have = amount(player.getUniqueId(), entry.getKey());
            boolean done = have >= entry.getValue();
            int owned = Bag.count(player, new ItemStack(entry.getKey()));
            menu.set(slot++, Menu.icon(done ? Material.LIME_DYE : entry.getKey(), null, Menu.bar(have, entry.getValue()),
                    "Livré : " + have + " sur " + entry.getValue(), done ? "Terminé !" : "Tu en as : " + owned,
                    done ? "" : "Clique pour livrer"), done ? null : p -> {
                deliver(p, collection, entry.getKey(), entry.getValue());
                show(p, collection);
            });
        }
        menu.set(49, Menu.icon(Material.BARRIER, "Retour"), this::open);
        menu.set(51, Menu.icon(Material.NETHER_STAR, "Récompense", "+ " + economy.format(collection.money()),
                "Bonus permanent : " + collection.text(), "Gardé même après ta mort"));
        menu.open(player);
    }

    private void deliver(Player player, Collection collection, Material item, int goal) {
        if (economy.blockedCreative(player)) return;
        UUID id = player.getUniqueId();
        int before = amount(id, item);
        ItemStack sample = new ItemStack(item);
        int count = Math.min(goal - before, Bag.count(player, sample));
        if (count <= 0) {
            player.sendMessage(hardcore.messages().get("collection-rien"));
            return;
        }
        attempts.run(player, () -> {
            store.save(id, item.name(), before + count);
            Bag.remove(player, sample, count);
            player.saveData();
            given.computeIfAbsent(id, k -> new HashMap<>()).put(item.name(), before + count);
            if (!complete(id, collection)) return;
            if (collection.money() > 0) economy.store().change(id, collection.money(), "collection " + collection.key());
            perks.refresh(player);
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1);
            hardcore.plugin().getServer().broadcast(hardcore.messages().get("collection-finie", "joueur", player.getName(),
                    "collection", collection.name(), "bonus", collection.text()));
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        open(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return List.of();
    }
}
