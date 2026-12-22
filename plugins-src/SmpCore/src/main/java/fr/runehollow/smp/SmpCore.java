package fr.runehollow.smp;

import fr.runehollow.smp.claim.ClaimModule;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.look.LookModule;
import fr.runehollow.smp.quest.QuestModule;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.teleport.TeleportModule;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.villager.VillagerModule;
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
    private TeleportModule teleport;
    private RaceModule races;
    private ClanModule clans;
    private ClaimModule claims;
    private JobModule jobs;
    private QuestModule quests;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            getServer().getPluginManager().registerEvents(new Menu.Clicks(this), this);
            hardcore = new HardcoreModule(this);
            hardcore.start();
            economy = new EconomyModule(this, hardcore);
            economy.start();
            teleport = new TeleportModule(hardcore);
            teleport.start();
            races = new RaceModule(hardcore, teleport);
            races.start();
            clans = new ClanModule(hardcore, economy);
            clans.start();
            claims = new ClaimModule(hardcore, clans);
            claims.start();
            jobs = new JobModule(hardcore, economy, races);
            jobs.start();
            quests = new QuestModule(hardcore, economy, teleport, clans, claims, jobs);
            quests.start();
            new LookModule(hardcore, jobs).start();
            new VillagerModule(hardcore, economy, clans).start();
            getLogger().info("SmpCore prêt : tous les modules sont actifs.");
        } catch (Exception e) {
            // Sans la liste des morts, ils pourraient tous revenir : on ferme la porte.
            getLogger().log(Level.SEVERE, "Démarrage impossible, connexions bloquées par sécurité.", e);
            getServer().getPluginManager().registerEvents(new ClosedDoor(), this);
        }
    }

    @Override
    public void onDisable() {
        if (quests != null) quests.stop();
        if (jobs != null) jobs.stop();
        if (claims != null) claims.stop();
        if (clans != null) clans.stop();
        if (races != null) races.stop();
        if (teleport != null) teleport.stop();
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
