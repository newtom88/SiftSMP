package fr.runehollow.smp.world;

import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Commands;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Événements du monde : dimensions fermées, Lune de sang, largage et spawners. */
public final class WorldModule implements TabExecutor {

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final JobModule jobs;
    private WorldLocks locks;
    private BloodMoon moon;
    private Airdrop airdrop;
    private Spawners spawners;
    private Frontier frontier;

    public WorldModule(HardcoreModule hardcore, EconomyModule economy, JobModule jobs) {
        this.jobs = jobs;
        this.hardcore = hardcore;
        this.economy = economy;
    }

    public void start() throws Exception {
        JavaPlugin plugin = hardcore.plugin();
        locks = new WorldLocks(hardcore, plugin.getDataFolder().toPath().resolve("monde.db"));
        moon = new BloodMoon(hardcore);
        airdrop = new Airdrop(hardcore);
        spawners = new Spawners(hardcore, economy, jobs);
        frontier = new Frontier(hardcore);
        frontier.start();
        var events = plugin.getServer().getPluginManager();
        events.registerEvents(locks, plugin);
        events.registerEvents(moon, plugin);
        events.registerEvents(airdrop, plugin);
        events.registerEvents(spawners, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            locks.tick();
            moon.tick();
            airdrop.tick();
        }, 20, 20);
        Commands.register(plugin, locks, "dimensions");
        Commands.register(plugin, frontier, "carte");
        Commands.register(plugin, this, "lunedesang", "largage", "spawners");
    }

    public void stop() {
        if (frontier != null) frontier.stop();
        if (moon != null) moon.end();
        if (airdrop != null) airdrop.clear();
        if (locks != null) locks.stop();
    }

    public boolean bloodMoon() {
        return moon.active();
    }

    /** Lieu du largage en cours, ou null. */
    public String airdrop() {
        return airdrop.status();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName()) {
            case "spawners" -> {
                if (!(sender instanceof Player player)) return false;
                if (hardcore.registry().dead(player.getUniqueId()).isEmpty()) spawners.shop(player);
            }
            case "lunedesang" -> {
                if (args.length == 1 && args[0].equals("fin")) moon.end();
                else if (!moon.begin()) sender.sendMessage(hardcore.messages().get("lune-impossible"));
            }
            default -> {
                String place = airdrop.status();
                if (args.length == 1 && args[0].equals("lancer") && sender.hasPermission("smp.admin")) airdrop.launch();
                else sender.sendMessage(place == null ? hardcore.messages().get("largage-aucun")
                        : hardcore.messages().get("largage-lieu", "lieu", place));
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1 || !sender.hasPermission("smp.admin")) return List.of();
        return switch (command.getName()) {
            case "lunedesang" -> List.of("debut", "fin");
            case "largage" -> List.of("lancer");
            default -> List.of();
        };
    }
}
