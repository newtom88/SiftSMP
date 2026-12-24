package fr.runehollow.smp.api;

import com.google.gson.Gson;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.death.DeathModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.economy.EconomyStore;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.race.Race;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.world.WorldModule;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** Ce que le serveur montre à un site web. Les textes sont préparés par le jeu, le serveur web ne fait que les lire. */
public final class ApiModule implements TabExecutor {

    private static final int TOP = 10;

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final RaceModule races;
    private final ClanModule clans;
    private final JobModule jobs;
    private final DeathModule deaths;
    private final WorldModule world;
    private final Attempts attempts;
    private final NamespacedKey secret;
    private final Gson gson = new Gson();
    private final Map<String, String> pages = new ConcurrentHashMap<>();
    private final Map<String, World> worlds = new LinkedHashMap<>();
    private ApiKey key;
    private ApiServer server;
    private MapTiles tiles;

    public ApiModule(HardcoreModule hardcore, EconomyModule economy, RaceModule races, ClanModule clans, JobModule jobs,
                     DeathModule deaths, WorldModule world) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.races = races;
        this.clans = clans;
        this.jobs = jobs;
        this.deaths = deaths;
        this.world = world;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.secret = new NamespacedKey(hardcore.plugin(), "position_cachee");
    }

    /** Une panne ici ne doit pas empêcher de jouer : elle est signalée, et le serveur continue sans API. */
    public void start() {
        Commands.register(plugin(), this, "api", "position");
        var config = plugin().getConfig();
        if (!config.getBoolean("api.actif")) return;
        String address = config.getString("api.adresse", "127.0.0.1");
        int port = config.getInt("api.port");
        try {
            worlds.put("overworld", SpotFinder.world(World.Environment.NORMAL));
            worlds.put("end", SpotFinder.world(World.Environment.THE_END));
            worlds.values().removeIf(java.util.Objects::isNull);
            key = new ApiKey(plugin().getDataFolder().toPath().resolve("api-cle.txt"));
            if (config.getBoolean("api.carte")) tiles = new MapTiles(plugin(), Map.copyOf(worlds));
            refresh();
            rankings();
            server = new ApiServer(address, port, key, new ApiServer.Source() {
                @Override
                public String json(String name) {
                    return pages.get(name);
                }

                @Override
                public byte[] tile(String world, int x, int z) throws IOException {
                    return tiles == null ? null : tiles.read(world, x, z);
                }
            });
            plugin().getServer().getScheduler().runTaskTimer(plugin(), this::refresh, 40, 40);
            plugin().getServer().getScheduler().runTaskTimer(plugin(), this::rankings, 1200, 1200);
            plugin().getLogger().info("API prête sur http://" + address + ":" + server.port() + "/api/serveur");
        } catch (IOException | RuntimeException e) {
            plugin().getLogger().log(Level.WARNING, "API du site indisponible (port " + port + " déjà pris ?). Le jeu continue sans elle.", e);
        }
    }

    public void stop() {
        if (server != null) server.stop();
    }

    // ─── Pages ──────────────────────────────────────────────────────────

    private void refresh() {
        List<Map<String, Object>> players = new ArrayList<>();
        int alive = 0;
        for (Player player : plugin().getServer().getOnlinePlayers()) {
            // Le staff invisible n'est pas là, ici comme en jeu.
            if (Hidden.is(player) || Hidden.onDuty(player)) continue;
            boolean ghost = hardcore.registry().dead(player.getUniqueId()).isPresent();
            if (!ghost) alive++;
            players.add(describe(player, ghost));
        }
        pages.put("joueurs", gson.toJson(Map.of("joueurs", players)));

        Map<String, Object> state = new LinkedHashMap<>();
        state.put("nom", "SiftSMP");
        state.put("version", plugin().getServer().getMinecraftVersion());
        state.put("connectes", players.size());
        state.put("places", plugin().getServer().getMaxPlayers());
        state.put("vivants", alive);
        state.put("morts", hardcore.registry().allDead().size());
        state.put("tps", Math.round(Math.min(20, plugin().getServer().getTPS()[0]) * 10) / 10.0);
        state.put("lune_de_sang", world.bloodMoon());
        state.put("largage", world.airdrop() == null ? "" : world.airdrop());
        pages.put("serveur", gson.toJson(state));

        List<Map<String, Object>> maps = new ArrayList<>();
        if (tiles != null) worlds.forEach((name, each) -> maps.add(Map.of("nom", name, "taille", (long) each.getWorldBorder().getSize(),
                "x", each.getSpawnLocation().getBlockX(), "z", each.getSpawnLocation().getBlockZ())));
        pages.put("carte", gson.toJson(Map.of("morceau", MapTiles.SIZE, "mondes", maps)));
    }

    private Map<String, Object> describe(Player player, boolean ghost) {
        Map<String, Object> shown = new LinkedHashMap<>();
        shown.put("nom", player.getName());
        shown.put("uuid", player.getUniqueId().toString());
        Race race = races.race(player);
        shown.put("race", race == null ? "" : race.key());
        String tag = clans.tag(player.getUniqueId());
        shown.put("clan", tag == null ? "" : tag);
        shown.put("fantome", ghost);
        if (located(player, ghost)) {
            Location at = player.getLocation();
            shown.put("monde", worlds.entrySet().stream().filter(e -> e.getValue().equals(at.getWorld())).map(Map.Entry::getKey).findFirst()
                    .orElse(at.getWorld().getEnvironment() == World.Environment.NETHER ? "nether" : "autre"));
            shown.put("x", at.getBlockX());
            shown.put("z", at.getBlockZ());
        }
        return shown;
    }

    /** Un joueur garde les moyens de se cacher que lui donne le jeu. */
    private boolean located(Player player, boolean ghost) {
        return plugin().getConfig().getBoolean("api.positions") && !ghost && !player.isSneaking()
                && !player.hasPotionEffect(PotionEffectType.INVISIBILITY) && !hides(player);
    }

    private boolean hides(Player player) {
        return player.getPersistentDataContainer().has(secret, PersistentDataType.BYTE);
    }

    private void rankings() {
        attempts.run(null, () -> {
            Map<String, Object> all = new LinkedHashMap<>();
            List<Map<String, Object>> rich = new ArrayList<>();
            for (EconomyStore.Account account : economy.store().top(TOP)) rich.add(Map.of("nom", account.name(), "valeur", account.balance()));
            all.put("richesse", rich);
            all.put("metiers", jobs.book().totals(TOP).stream().map(e -> Map.of("nom", name(e.getKey()), "valeur", e.getValue())).toList());
            all.put("clans", clans.registry().all().stream()
                    .sorted(Comparator.comparingInt((Clan c) -> clans.levels().level(c.id())).reversed()).limit(TOP)
                    .map(c -> Map.of("nom", c.name(), "tag", c.tag(), "membres", c.members().size(), "valeur", clans.levels().level(c.id()))).toList());
            all.put("vies", deaths.longestLives(TOP).stream().map(d -> Map.of("nom", d.name(), "valeur", d.lived() / 20)).toList());
            pages.put("classements", gson.toJson(all));
        });
    }

    private String name(UUID id) {
        String name = plugin().getServer().getOfflinePlayer(id).getName();
        return name == null ? "?" : name;
    }

    // ─── Commandes ──────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("position")) {
            if (!(sender instanceof Player player)) return false;
            boolean hide = !hides(player);
            if (hide) player.getPersistentDataContainer().set(secret, PersistentDataType.BYTE, (byte) 1);
            else player.getPersistentDataContainer().remove(secret);
            player.sendMessage(hardcore.messages().get(hide ? "position-cachee" : "position-visible"));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("nouvelle-cle") && key != null) {
            try {
                key.renew();
                sender.sendMessage(hardcore.messages().get("api-nouvelle-cle"));
            } catch (IOException e) {
                plugin().getLogger().log(Level.WARNING, "Clé de l'API non enregistrée", e);
                sender.sendMessage(hardcore.messages().get("api-etat", "etat", "clé non enregistrée, voir la console"));
            }
            return true;
        }
        if (args.length > 0) return false;
        // La clé elle-même n'est jamais affichée : un écran se partage vite.
        sender.sendMessage(hardcore.messages().get("api-etat", "etat", server == null ? "arrêtée" : "active, port " + server.port()));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return command.getName().equals("api") && args.length == 1 ? List.of("nouvelle-cle") : List.of();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }
}
