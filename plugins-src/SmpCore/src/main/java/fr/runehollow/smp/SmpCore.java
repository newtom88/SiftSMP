package fr.runehollow.smp;

import fr.runehollow.smp.claim.ClaimModule;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.hub.HubModule;
import fr.runehollow.smp.look.LookModule;
import fr.runehollow.smp.quest.QuestModule;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.teleport.TeleportModule;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.collection.CollectionModule;
import fr.runehollow.smp.job.JobConfig;
import fr.runehollow.smp.ranking.RankingModule;
import fr.runehollow.smp.spirit.SpiritModule;
import fr.runehollow.smp.util.Perks;
import fr.runehollow.smp.welcome.WelcomeModule;
import fr.runehollow.smp.stall.StallModule;
import fr.runehollow.smp.death.DeathModule;
import fr.runehollow.smp.war.WarModule;
import fr.runehollow.smp.world.WorldModule;
import fr.runehollow.smp.board.BoardModule;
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
    private DeathModule deaths;
    private WorldModule world;
    private StallModule stalls;
    private WarModule wars;
    private Perks perks;
    private WelcomeModule welcome;
    private CollectionModule collections;
    private SpiritModule spirit;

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
            perks = new Perks(this);
            perks.source(races::perks);
            jobs = new JobModule(hardcore, economy, races);
            jobs.start();
            jobs.onAction((player, source, name, count) -> races.skills().gain(player,
                    Math.min(count, 5) * (source == JobConfig.Source.MONSTRES ? 3L : 1L)));
            quests = new QuestModule(hardcore, economy, teleport, clans, claims, jobs);
            quests.start();
            new LookModule(hardcore, jobs).start();
            new VillagerModule(hardcore, economy, clans).start();
            deaths = new DeathModule(hardcore, economy, clans);
            deaths.start();
            world = new WorldModule(hardcore, economy);
            world.start();
            stalls = new StallModule(hardcore, economy, claims);
            stalls.start();
            wars = new WarModule(hardcore, economy, clans);
            wars.start();
            clans.levels().connect(teleport.warmup(), claims);
            welcome = new WelcomeModule(hardcore, economy, teleport, races, claims);
            welcome.start();
            collections = new CollectionModule(hardcore, economy, perks);
            collections.start();
            spirit = new SpiritModule(hardcore, economy, races, world, perks);
            spirit.start();
            new RankingModule(hardcore, economy, jobs, clans, deaths, collections, welcome).start();
            perks.start();
            new HubModule(hardcore, economy, races, clans).start();
            new BoardModule(hardcore, economy, races, clans, deaths, world, wars, welcome).start();
            getLogger().info("SmpCore prêt : tous les modules sont actifs.");
        } catch (Exception e) {
            // Sans la liste des morts, ils pourraient tous revenir : on ferme la porte.
            getLogger().log(Level.SEVERE, "Démarrage impossible, connexions bloquées par sécurité.", e);
            getServer().getPluginManager().registerEvents(new ClosedDoor(), this);
        }
    }

    @Override
    public void onDisable() {
        if (spirit != null) spirit.stop();
        if (collections != null) collections.stop();
        if (welcome != null) welcome.stop();
        if (wars != null) wars.stop();
        if (stalls != null) stalls.stop();
        if (world != null) world.stop();
        if (deaths != null) deaths.stop();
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
