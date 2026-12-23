package fr.runehollow.smp.lag;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Contre le lag et ses injustices : nettoyage, empilement, et morts annulées. */
public final class LagModule implements TabExecutor {

    private final HardcoreModule hardcore;
    private final LagDeaths deaths;
    private final ClearLag clear;
    private final MobStacks stacks;

    public LagModule(HardcoreModule hardcore) {
        this.hardcore = hardcore;
        this.deaths = new LagDeaths(hardcore);
        this.clear = new ClearLag(this);
        this.stacks = new MobStacks(this);
    }

    public void start() {
        for (Listener listener : new Listener[]{deaths, stacks}) plugin().getServer().getPluginManager().registerEvents(listener, plugin());
        deaths.start();
        clear.start();
        stacks.start();
        Commands.register(plugin(), this, "clearlag");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length == 0 ? "info" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "info" -> info(sender);
            case "lancer" -> clear.schedule();
            case "maintenant" -> clear.clean();
            default -> {
                return false;
            }
        }
        return true;
    }

    private void info(CommandSender sender) {
        sender.sendMessage(Component.text(String.format(Locale.FRANCE, "Serveur : %.1f TPS, %d objets à nettoyer", deaths.tps(), clear.litter().size()), NamedTextColor.GOLD));
        for (World world : plugin().getServer().getWorlds()) {
            List<LivingEntity> piles = world.getLivingEntities().stream().filter(e -> stacks.count(e) > 1).toList();
            sender.sendMessage(Component.text(world.getName() + " : " + world.getLoadedChunks().length + " chunks, "
                    + ClearLag.count(world, LivingEntity.class) + " créatures, " + ClearLag.count(world, Item.class) + " objets, "
                    + piles.size() + " piles (" + piles.stream().mapToInt(stacks::count).sum() + " créatures dedans)", NamedTextColor.GRAY));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return args.length != 1 ? List.of() : Stream.of("info", "lancer", "maintenant").filter(o -> o.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }

    JavaPlugin plugin() {
        return hardcore.plugin();
    }

    Messages messages() {
        return hardcore.messages();
    }
}
