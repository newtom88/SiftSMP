package fr.runehollow.smp.hardcore;

import fr.runehollow.smp.util.Messages;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import java.util.logging.Level;

/** Assemble le hardcore et porte les deux actions importantes : mourir et ressusciter. */
public final class HardcoreModule {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm").withZone(ZoneId.of("Europe/Paris"));

    private final JavaPlugin plugin;
    private final Messages messages;
    private final SoulTotem totem;
    private final CombatTracker combat;
    private final List<Consumer<UUID>> deathHooks = new ArrayList<>();
    private final List<Consumer<Player>> reviveHooks = new ArrayList<>();
    private ToIntFunction<UUID> healthBonus = id -> 0;
    private SoulStore store;
    private SoulRegistry registry;

    public HardcoreModule(JavaPlugin plugin) {
        this.plugin = plugin;
        this.messages = new Messages(plugin);
        this.totem = new SoulTotem(plugin);
        this.combat = new CombatTracker(plugin, messages);
    }

    public void start() throws Exception {
        Files.createDirectories(plugin.getDataFolder().toPath());
        store = new SqliteSoulStore(plugin.getDataFolder().toPath().resolve("ames.db"));
        registry = new SoulRegistry(store);
        totem.registerRecipe();

        for (World world : plugin.getServer().getWorlds()) {
            if (world.isHardcore()) {
                plugin.getLogger().warning("Mets hardcore=false dans server.properties : le plugin gère déjà la mort.");
                break;
            }
        }

        SoulMenu menu = new SoulMenu(this);
        var events = plugin.getServer().getPluginManager();
        events.registerEvents(new HardcoreListener(this, combat, menu), plugin);
        events.registerEvents(combat, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, combat::tick, 20, 20);

        HardcoreCommands commands = new HardcoreCommands(this, menu);
        for (String name : new String[]{"ames", "rez", "smp"}) {
            var command = plugin.getCommand(name);
            if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : " + name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
    }

    public void stop() {
        if (store == null) return;
        try {
            store.close();
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Fermeture de la base des âmes", e);
        }
    }

    /** Permet aux autres modules (argent, claims...) de réagir à une mort définitive. */
    public void onDeath(Consumer<UUID> hook) {
        deathHooks.add(hook);
    }

    /** Demi-coeurs ajoutés ou retirés par un autre module (races). */
    public void healthBonus(ToIntFunction<UUID> bonus) {
        healthBonus = bonus;
    }

    /** Vie maximum selon les résurrections et la race. Retourne la valeur en demi-coeurs. */
    public int applyHealth(Player player) {
        Soul soul = registry.get(player.getUniqueId(), player.getName());
        int health = rules().maxHealth(soul.revivals(), healthBonus.applyAsInt(player.getUniqueId()));
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (attribute != null && attribute.getBaseValue() != health) attribute.setBaseValue(health);
        if (attribute != null && !player.isDead() && player.getHealth() > attribute.getValue()) {
            player.setHealth(attribute.getValue());
        }
        return health;
    }

    /** Appelé quand un joueur en ressuscite un autre avec un totem. */
    public void onRevive(Consumer<Player> hook) {
        reviveHooks.add(hook);
    }

    void fireDeath(UUID id) {
        for (Consumer<UUID> hook : deathHooks) {
            try {
                hook.accept(id);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Conséquence de mort non appliquée pour " + id, e);
            }
        }
    }

    /** Échange des totems contre une vie. Rien n'est consommé si quoi que ce soit échoue. */
    public void payAndRevive(Player payer, UUID id) {
        Soul soul = registry.dead(id).orElse(null);
        if (soul == null) {
            payer.sendMessage(messages.get("plus-mort"));
            return;
        }
        int cost = rules().cost(soul.revivals());
        if (totem.count(payer) < cost) {
            payer.sendMessage(messages.get("totems-insuffisants",
                    "cout", String.valueOf(cost), "joueur", soul.name()));
            return;
        }
        if (!revive(soul, payer.getName(), true)) {
            payer.sendMessage(messages.get("erreur"));
            return;
        }
        totem.take(payer, cost);
        reviveHooks.forEach(hook -> hook.accept(payer));
        payer.getWorld().strikeLightningEffect(payer.getLocation());
    }

    /** counted=false pour un /rez admin : ni coeur perdu, ni coût augmenté. */
    public boolean revive(Soul soul, String by, boolean counted) {
        try {
            if (!registry.revive(soul.id(), by, counted)) return false;
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Résurrection de " + soul.name() + " non enregistrée", e);
            return false;
        }
        plugin.getServer().broadcast(messages.get("resurrection-annonce", "auteur", by, "joueur", soul.name()));
        return true;
    }

    public Component deathScreen(Soul soul) {
        return messages.get("mort-ecran", "cause", soul.cause(), "date", date(soul.diedAt()));
    }

    public static String date(long millis) {
        return DATE.format(Instant.ofEpochMilli(millis));
    }

    /** Relu à chaque appel pour que /smp reload fonctionne. */
    public HardcoreRules rules() {
        var config = plugin.getConfig();
        return new HardcoreRules(config.getInt("hardcore.vie-de-base", 20),
                config.getInt("hardcore.perte-par-resurrection", 4),
                config.getInt("hardcore.vie-minimum", 8),
                config.getInt("hardcore.cout-maximum", 5));
    }

    public JavaPlugin plugin() {
        return plugin;
    }

    public Messages messages() {
        return messages;
    }

    public SoulTotem totem() {
        return totem;
    }

    public CombatTracker combat() {
        return combat;
    }

    public SoulRegistry registry() {
        return registry;
    }
}
