package fr.runehollow.smp.clan;

import java.util.function.Predicate;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Clans : rôles, banque, alliances, tags. */
public final class ClanModule implements Listener {

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final Attempts attempts;
    /** Copie des tags lisible depuis le thread du chat. */
    private final Map<UUID, String> tags = new ConcurrentHashMap<>();
    private final List<Consumer<UUID>> goneHooks = new ArrayList<>();
    private final ClanLevels levels = new ClanLevels(this);
    private Predicate<UUID> war = clan -> false;
    private ClanStore store;
    private ClanRegistry registry;

    public ClanModule(HardcoreModule hardcore, EconomyModule economy) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
    }

    public void start() throws Exception {
        store = new ClanStore(plugin().getDataFolder().toPath().resolve("clans.db"));
        registry = new ClanRegistry(store);
        hardcore.onDeath(id -> registry.of(id).ifPresent(clan -> {
            settle(clan);
            if (registry.get(clan.id()).isPresent()) mourn(clan);
        }));
        // Rattrape une coupure survenue juste après une mort.
        for (Clan clan : new ArrayList<>(registry.all())) settle(clan);
        refreshTags();

        levels.start();
        plugin().getServer().getPluginManager().registerEvents(this, plugin());
        hardcore.combat().truce(this::truce);
        economy.partners(id -> registry.of(id).map(clan -> clan.members().stream().map(Clan.Member::id).toList()).orElse(List.of(id)));
        ClanCommands commands = new ClanCommands(this);
        for (String name : new String[]{"clan", "cc"}) {
            var command = plugin().getCommand(name);
            if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : " + name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
    }

    public void stop() {
        if (store == null) return;
        levels.stop();
        attempts.run(null, store::close);
    }

    /** Appelé quand un clan est dissous ou s'éteint. */
    public void onGone(Consumer<UUID> hook) {
        goneHooks.add(hook);
    }

    boolean alive(UUID id) {
        return hardcore.registry().dead(id).isEmpty();
    }

    private void settle(Clan clan) {
        attempts.run(null, () -> {
            ClanRegistry.Fate fate = registry.settle(clan, this::alive);
            if (fate.extinct()) {
                economy.store().wipe(clan.id());
                registry.dissolve(clan);
                goneHooks.forEach(hook -> hook.accept(clan.id()));
                refreshTags();
                plugin().getServer().broadcast(messages().get("clan-eteint", "clan", clan.name()));
            } else if (fate.leader() != null) {
                tell(clan, messages().get("clan-nouveau-chef", "joueur", fate.leader().name()));
            }
        });
    }

    /** Tout confier à la banque ne doit pas annuler la perte d'argent d'une mort. */
    private void mourn(Clan clan) {
        int percent = Math.clamp(plugin().getConfig().getInt("clans.perte-mort"), 0, 100);
        attempts.run(null, () -> {
            long lost = economy.store().balance(clan.id()) * percent / 100;
            if (lost > 0 && economy.store().change(clan.id(), -lost, "mort d'un membre")) {
                tell(clan, messages().get("clan-perte-mort", "montant", economy.format(lost), "pourcent", percent));
            }
        });
    }

    /** Clans en pleine guerre : personne n'y entre ni n'en sort. */
    public void war(Predicate<UUID> running) {
        war = running;
    }

    boolean atWar(UUID clan) {
        return war.test(clan);
    }

    boolean fighting(Player player) {
        return hardcore.combat().refuses(player);
    }

    /** Débite le prix, puis crée le clan. Remboursé si la création échoue. */
    void create(Player player, String name, String tag) {
        long price = Math.max(0, plugin().getConfig().getLong("clans.prix-creation"));
        attempts.run(player, () -> {
            if (!economy.store().change(player.getUniqueId(), -price, "creation clan " + name)) {
                player.sendMessage(messages().get("pas-assez", "montant", economy.format(price)));
                return;
            }
            UUID id = UUID.randomUUID();
            try {
                economy.store().open(id, "clan:" + name, 0);
                registry.create(id, name, tag, player.getUniqueId(), player.getName(), System.currentTimeMillis());
            } catch (SQLException e) {
                economy.store().change(player.getUniqueId(), price, "remboursement clan " + name);
                throw e;
            }
            refreshTags();
            plugin().getServer().broadcast(messages().get("clan-cree", "joueur", player.getName(), "clan", name, "tag", tag));
        });
    }

    /** La banque revient au chef. */
    void dissolve(Player leader, Clan clan) {
        if (!levels.chestEmpty(clan.id())) {
            leader.sendMessage(messages().get("clan-coffre-plein"));
            return;
        }
        attempts.run(leader, () -> {
            long bank = economy.store().balance(clan.id());
            if (bank > 0 && !economy.store().transfer(clan.id(), leader.getUniqueId(), bank)) {
                throw new SQLException("Banque non rendue : " + clan.name());
            }
            tell(clan, messages().get("clan-dissous", "clan", clan.name()));
            registry.dissolve(clan);
            goneHooks.forEach(hook -> hook.accept(clan.id()));
            refreshTags();
        });
    }

    public void tell(Clan clan, Component message) {
        for (Clan.Member member : clan.members()) {
            Player online = plugin().getServer().getPlayer(member.id());
            if (online != null) online.sendMessage(message);
        }
    }

    // ─── Affichage ──────────────────────────────────────────────────────

    void refreshTags() {
        tags.clear();
        for (Clan clan : registry.all()) clan.members().forEach(m -> tags.put(m.id(), clan.tag()));
    }

    /** null sans clan. Lisible depuis n'importe quel thread. */
    public String tag(UUID player) {
        return tags.get(player);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        registry.of(player.getUniqueId()).flatMap(c -> c.member(player.getUniqueId()))
                .filter(m -> !m.name().equals(player.getName())).ifPresent(m -> attempts.run(null, () -> {
                    registry.rename(player.getUniqueId(), player.getName());
                    refreshTags();
                }));
    }

    /** En hardcore, un coup perdu tuerait un allié pour de bon. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim) || plugin().getConfig().getBoolean("clans.tir-allie")) return;
        Player attacker = hardcore.combat().attacker(event);
        if (attacker != null && !attacker.equals(victim)
                && registry.friends(attacker.getUniqueId(), victim.getUniqueId())) event.setCancelled(true);
    }

    private boolean truce(Player attacker, Player victim) {
        return !plugin().getConfig().getBoolean("clans.tir-allie") && registry.friends(attacker.getUniqueId(), victim.getUniqueId());
    }

    // ─── Accès ──────────────────────────────────────────────────────────

    public ClanLevels levels() {
        return levels;
    }

    public ClanRegistry registry() {
        return registry;
    }

    EconomyModule economy() {
        return economy;
    }

    Attempts attempts() {
        return attempts;
    }

    public JavaPlugin plugin() {
        return hardcore.plugin();
    }

    public Messages messages() {
        return hardcore.messages();
    }
}
