package fr.runehollow.smp.util;

import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.logging.Level;

/** Exécute une action sur une base ; en cas de panne, prévient le joueur et la console. */
public record Attempts(JavaPlugin plugin, Messages messages) {

    @FunctionalInterface
    public interface Action {
        void run() throws SQLException;
    }

    public boolean run(CommandSender who, Action action) {
        try {
            action.run();
            return true;
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Erreur de base de données", e);
            if (who != null) who.sendMessage(messages.get("erreur"));
            return false;
        }
    }
}
