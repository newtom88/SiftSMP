package fr.runehollow.smp.util;

import org.bukkit.command.TabExecutor;
import org.bukkit.plugin.java.JavaPlugin;

/** Relie des commandes de plugin.yml à leur code. */
public final class Commands {

    private Commands() {
    }

    public static void register(JavaPlugin plugin, TabExecutor executor, String... names) {
        for (String name : names) {
            var command = plugin.getCommand(name);
            if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : " + name);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
    }
}
