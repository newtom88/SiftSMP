package fr.runehollow.smp;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

/** Point d'entrée : chaque système du serveur est un module démarré ici. */
public final class SmpCore extends JavaPlugin {

    private HardcoreModule hardcore;
    private EconomyModule economy;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            getServer().getPluginManager().registerEvents(new Menu.Clicks(this), this);
            hardcore = new HardcoreModule(this);
            hardcore.start();
            economy = new EconomyModule(this, hardcore);
            economy.start();
            getLogger().info("SmpCore prêt : hardcore et économie actifs.");
        } catch (Exception e) {
            // Sans la liste des morts, ils pourraient tous revenir : on ferme la porte.
            getLogger().log(Level.SEVERE, "Démarrage impossible, connexions bloquées par sécurité.", e);
            getServer().getPluginManager().registerEvents(new ClosedDoor(), this);
        }
    }

    @Override
    public void onDisable() {
        if (economy != null) economy.stop();
        if (hardcore != null) hardcore.stop();
    }

    private static final class ClosedDoor implements Listener {
        @EventHandler(priority = EventPriority.HIGHEST)
        public void onLogin(AsyncPlayerPreLoginEvent event) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    Component.text("Serveur en maintenance, réessaie plus tard."));
        }
    }
}
