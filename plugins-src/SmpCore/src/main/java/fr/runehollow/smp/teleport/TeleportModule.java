package fr.runehollow.smp.teleport;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Messages;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.function.Predicate;

/** Homes, téléportation aléatoire et demandes entre joueurs. */
public final class TeleportModule {

    private final HardcoreModule hardcore;
    private final Attempts attempts;
    private final Warmup warmup;
    private Predicate<Player> overworldLock = player -> false;
    private TeleportStore store;

    public TeleportModule(HardcoreModule hardcore) {
        this.hardcore = hardcore;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.warmup = new Warmup(hardcore);
    }

    public void start() throws Exception {
        store = new TeleportStore(plugin().getDataFolder().toPath().resolve("teleportation.db"));
        RandomTeleport rtp = new RandomTeleport(this);
        TeleportCommands commands = new TeleportCommands(this, rtp);
        plugin().getServer().getPluginManager().registerEvents(rtp, plugin());
        plugin().getServer().getPluginManager().registerEvents(warmup, plugin());
        plugin().getServer().getPluginManager().registerEvents(commands, plugin());
        for (String name : new String[]{"home", "sethome", "delhome", "rtp", "tpa", "tpahere", "tpaccept", "tpdeny"}) {
            var command = plugin().getCommand(name);
            if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : " + name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
    }

    public void stop() {
        if (store != null) attempts.run(null, store::close);
    }

    /** Une race partie d'une autre dimension ne peut pas rentrer avec /rtp. */
    public void overworldLock(Predicate<Player> lock) {
        overworldLock = lock;
    }

    boolean overworldLocked(Player player) {
        return overworldLock.test(player);
    }

    public JavaPlugin plugin() {
        return hardcore.plugin();
    }

    public Messages messages() {
        return hardcore.messages();
    }

    public Attempts attempts() {
        return attempts;
    }

    public Warmup warmup() {
        return warmup;
    }

    public TeleportStore store() {
        return store;
    }
}
