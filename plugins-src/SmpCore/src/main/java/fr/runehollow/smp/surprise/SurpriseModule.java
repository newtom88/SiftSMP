package fr.runehollow.smp.surprise;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Messages;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.ObjIntConsumer;
import java.util.stream.Stream;

/** De temps en temps, quelque chose arrive dans le monde. */
public final class SurpriseModule implements TabExecutor {

    private final HardcoreModule hardcore;
    private final Map<String, Surprise> all = new LinkedHashMap<>();
    private Surprise current;
    private boolean starting;
    private String last = "";
    private long next;
    private int second;

    public SurpriseModule(HardcoreModule hardcore, EconomyModule economy, ObjIntConsumer<Player> souls) {
        this.hardcore = hardcore;
        Merchant merchant = new Merchant(hardcore, economy);
        Invasion invasion = new Invasion(hardcore, economy, souls);
        all.put("meteorites", new Meteors(hardcore));
        all.put("marchand", merchant);
        all.put("invasion", invasion);
        plugin().getServer().getPluginManager().registerEvents(merchant, plugin());
        plugin().getServer().getPluginManager().registerEvents(invasion, plugin());
    }

    public void start() {
        schedule();
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::tick, 100, 20);
        Commands.register(plugin(), this, "evenement");
    }

    public void stop() {
        if (current != null) current.end();
        current = null;
    }

    /** L'intervalle, à un quart près : impossible de prévoir l'heure exacte. */
    private void schedule() {
        long minutes = Math.max(5, plugin().getConfig().getLong("surprises.intervalle"));
        next = System.currentTimeMillis() + (long) (minutes * 60_000 * ThreadLocalRandom.current().nextDouble(0.75, 1.25));
    }

    private void tick() {
        if (current != null) {
            if (!current.tick(second++)) {
                current.end();
                current = null;
                schedule();
            }
            return;
        }
        if (starting || System.currentTimeMillis() < next || !plugin().getConfig().getBoolean("surprises.actif")) return;
        schedule();
        long living = plugin().getServer().getOnlinePlayers().stream().filter(p -> hardcore.registry().dead(p.getUniqueId()).isEmpty()).count();
        if (living < plugin().getConfig().getInt("surprises.joueurs-min")) return;
        // Pas deux fois de suite le même.
        List<String> names = all.keySet().stream().filter(n -> !n.equals(last)).toList();
        launch(names.get(ThreadLocalRandom.current().nextInt(names.size())));
    }

    private boolean launch(String name) {
        Surprise surprise = all.get(name);
        if (surprise == null || current != null || starting) return false;
        starting = true;
        surprise.begin(ready -> {
            starting = false;
            if (!ready || !plugin().isEnabled()) return;
            last = name;
            second = 0;
            current = surprise;
        });
        return true;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && sender.hasPermission("smp.admin")) {
            if (args[0].equalsIgnoreCase("fin")) {
                stop();
                return true;
            }
            if (args.length != 2 || !args[0].equalsIgnoreCase("lancer") || !all.containsKey(args[1].toLowerCase(Locale.ROOT))) return false;
            if (!launch(args[1].toLowerCase(Locale.ROOT))) sender.sendMessage(messages().get("evenement-deja"));
            return true;
        }
        sender.sendMessage(current == null ? messages().get("evenement-aucun")
                : messages().get("evenement-en-cours", "nom", current.label(), "lieu", current.place()));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("smp.admin")) return List.of();
        Stream<String> options = args.length == 1 ? Stream.of("lancer", "fin") : args.length == 2 ? all.keySet().stream() : Stream.empty();
        return options.filter(o -> o.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }

    private Messages messages() {
        return hardcore.messages();
    }
}
