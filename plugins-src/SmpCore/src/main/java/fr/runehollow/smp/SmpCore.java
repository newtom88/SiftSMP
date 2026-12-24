package fr.runehollow.smp;

import fr.runehollow.smp.api.ApiModule;
import fr.runehollow.smp.util.Sheltered;
import fr.runehollow.smp.util.ConfigFile;
import fr.runehollow.smp.surprise.SurpriseModule;
import fr.runehollow.smp.war.OutpostModule;
import fr.runehollow.smp.guard.GuardModule;
import fr.runehollow.smp.mace.MaceModule;
import fr.runehollow.smp.beyond.BeyondModule;
import fr.runehollow.smp.board.BoardModule;
import fr.runehollow.smp.claim.ClaimModule;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.collection.CollectionModule;
import fr.runehollow.smp.death.DeathModule;
import fr.runehollow.smp.death.Snapshots;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.hub.HubModule;
import fr.runehollow.smp.job.JobConfig;
import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.lag.LagModule;
import fr.runehollow.smp.look.LookModule;
import fr.runehollow.smp.profile.ProfileModule;
import fr.runehollow.smp.quest.QuestModule;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.ranking.RankingModule;
import fr.runehollow.smp.spirit.SpiritModule;
import fr.runehollow.smp.staff.StaffModule;
import fr.runehollow.smp.stall.StallModule;
import fr.runehollow.smp.teleport.TeleportModule;
import fr.runehollow.smp.trade.TradeModule;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Perks;
import fr.runehollow.smp.villager.VillagerModule;
import fr.runehollow.smp.war.WarModule;
import fr.runehollow.smp.welcome.WelcomeModule;
import fr.runehollow.smp.world.WorldModule;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.function.Function;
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
    private BeyondModule beyond;
    private SpiritModule spirit;
    private StaffModule staff;
    private MaceModule maces;
    private SurpriseModule surprises;
    private ApiModule api;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ConfigFile.update(this);
        try {
            getServer().getPluginManager().registerEvents(new Menu.Clicks(this), this);
            hardcore = new HardcoreModule(this);
            hardcore.start();
            // Avant les autres : une mort par lag annulée ne doit exister pour personne.
            new LagModule(hardcore).start();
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
            world = new WorldModule(hardcore, economy, jobs);
            world.start();
            stalls = new StallModule(hardcore, economy, claims);
            stalls.start();
            wars = new WarModule(hardcore, economy, clans);
            wars.start();
            clans.war(wars::fighting);
            claims.siege(wars::siege);
            clans.levels().connect(teleport.warmup(), claims);
            perks.source(clans.levels()::blessing);
            welcome = new WelcomeModule(hardcore, economy, teleport, races, claims);
            welcome.start();
            collections = new CollectionModule(hardcore, economy, perks);
            collections.start();
            beyond = new BeyondModule(hardcore, economy, jobs);
            beyond.start();
            spirit = new SpiritModule(hardcore, economy, races, clans, world, beyond.shards(), perks);
            spirit.start();
            beyond.souls(spirit::reward);
            deaths.snapshots().only(item -> !races.wings().is(item) && !MaceModule.is(item));
            deaths.snapshots().keep(Snapshots.Part.RACE, keeper(races::snapshot, races::restore));
            deaths.snapshots().keep(Snapshots.Part.AMES, keeper(spirit::snapshot, (player, saved) -> spirit.restore(player, saved)));
            staff = new StaffModule(hardcore, economy, deaths);
            staff.start();
            Sheltered.rule(player -> welcome.newcomers().is(player) || races.isProtected(player) || staff.freeze().is(player));
            maces = new MaceModule(hardcore, economy, staff);
            maces.start();
            new GuardModule(hardcore, staff).start();
            new OutpostModule(hardcore, economy, clans, claims).start();
            surprises = new SurpriseModule(hardcore, economy, spirit::reward);
            surprises.start();
            new TradeModule(hardcore, economy).start();
            new ProfileModule(hardcore, economy, races, clans, jobs, deaths, collections, staff).start();
            new RankingModule(hardcore, economy, jobs, clans, deaths, collections, welcome).start();
            perks.start();
            new HubModule(hardcore, economy, races, clans).start();
            new BoardModule(hardcore, economy, races, clans, deaths, world, wars, welcome, staff).start();
            api = new ApiModule(hardcore, economy, races, clans, jobs, deaths, world);
            api.start();
            getLogger().info("SmpCore prêt : tous les modules sont actifs.");
        } catch (Exception e) {
            // Sans la liste des morts, ils pourraient tous revenir : on ferme la porte.
            getLogger().log(Level.SEVERE, "Démarrage impossible, connexions bloquées par sécurité.", e);
            getServer().getPluginManager().registerEvents(new ClosedDoor(), this);
        }
    }

    @FunctionalInterface
    private interface Restore {
        void run(Player player, String saved) throws SQLException;
    }

    private static Snapshots.Keeper keeper(Function<Player, String> save, Restore restore) {
        return new Snapshots.Keeper() {
            @Override
            public String save(Player player) {
                return save.apply(player);
            }

            @Override
            public void restore(Player player, String saved) throws SQLException {
                restore.run(player, saved);
            }
        };
    }

    @Override
    public void onDisable() {
        if (api != null) api.stop();
        if (surprises != null) surprises.stop();
        if (maces != null) maces.stop();
        if (staff != null) staff.stop();
        if (spirit != null) spirit.stop();
        if (beyond != null) beyond.stop();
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
