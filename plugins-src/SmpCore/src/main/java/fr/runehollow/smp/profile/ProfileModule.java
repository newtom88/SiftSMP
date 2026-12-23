package fr.runehollow.smp.profile;

import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.collection.CollectionModule;
import fr.runehollow.smp.death.DeathModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.hardcore.Soul;
import fr.runehollow.smp.job.Job;
import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.race.Race;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.staff.Rank;
import fr.runehollow.smp.staff.StaffModule;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.util.Menu;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** /profil : la fiche d'un joueur, même déconnecté. */
public final class ProfileModule implements TabExecutor {

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final RaceModule races;
    private final ClanModule clans;
    private final JobModule jobs;
    private final DeathModule deaths;
    private final CollectionModule collections;
    private final StaffModule staff;

    public ProfileModule(HardcoreModule hardcore, EconomyModule economy, RaceModule races, ClanModule clans, JobModule jobs,
                         DeathModule deaths, CollectionModule collections, StaffModule staff) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.races = races;
        this.clans = clans;
        this.jobs = jobs;
        this.deaths = deaths;
        this.collections = collections;
        this.staff = staff;
    }

    public void start() {
        Commands.register(hardcore.plugin(), this, "profil");
    }

    private void open(Player viewer, OfflinePlayer of) {
        economy.attempt(viewer, () -> {
            UUID id = of.getUniqueId();
            String name = String.valueOf(of.getName());
            boolean self = viewer.getUniqueId().equals(id);
            Player online = of.getPlayer();
            boolean here = online != null && !Hidden.from(viewer, online);
            Soul soul = hardcore.registry().dead(id).orElse(null);
            Rank rank = staff.ranks().of(id);
            Race race = races.race(id);
            Clan clan = clans.registry().of(id).orElse(null);
            Menu menu = new Menu(45, "Profil de " + name);

            List<String> lore = new ArrayList<>();
            if (rank != null) lore.add("Grade : " + rank.name());
            lore.add("État : " + (soul != null ? "mort" : "vivant") + (here ? ", en ligne" : ", hors ligne"));
            if (soul != null) lore.add("Cause : " + soul.cause());
            lore.add("Argent : " + economy.format(economy.store().balance(id)));
            ItemStack head = Menu.icon(Material.PLAYER_HEAD, name, lore.toArray(String[]::new));
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(of);
            head.setItemMeta(meta);
            menu.set(4, head);

            Material icon = race == null ? null : Material.matchMaterial(race.icon());
            menu.set(10, Menu.icon(icon == null ? Material.GRAY_DYE : icon, race == null ? "Aucune race" : race.label(), "Sa race dans cette vie"));
            menu.set(11, clan == null ? Menu.icon(Material.GRAY_BANNER, "Sans clan") : Menu.icon(Material.WHITE_BANNER, "[" + clan.tag() + "] " + clan.name(),
                    "Rôle : " + clan.member(id).map(m -> m.role().label()).orElse("membre"), "Membres : " + clan.members().size()));
            menu.set(12, Menu.icon(Material.CLOCK, "Temps", "Cette vie : " + played(of, Statistic.TIME_SINCE_DEATH),
                    "En tout : " + played(of, Statistic.PLAY_ONE_MINUTE)));
            menu.set(13, Menu.icon(Material.IRON_SWORD, "Combats", "Joueurs tués : " + of.getStatistic(Statistic.PLAYER_KILLS),
                    "Monstres tués : " + of.getStatistic(Statistic.MOB_KILLS), "Morts : " + of.getStatistic(Statistic.DEATHS)));
            long bounty = deaths.bounties().on(id);
            menu.set(14, Menu.icon(Material.TARGET, bounty > 0 ? "Recherché" : "Aucune prime", bounty > 0 ? "Prime : " + economy.format(bounty) : "Personne ne le cherche"));
            menu.set(15, Menu.icon(Material.BOOKSHELF, "Collections", collections.score(id) + " objet(s) terminé(s)"));
            menu.set(16, Menu.icon(Material.SPYGLASS, "Dernière visite", here ? "En ligne en ce moment"
                    : "Il y a " + Travel.duration(System.currentTimeMillis() - of.getLastSeen())));
            int slot = 19;
            for (Job job : Job.values()) {
                Material tool = Material.matchMaterial(job.icon());
                menu.set(slot++, Menu.icon(tool == null ? Material.PAPER : tool, job.label(), "Niveau : " + jobs.book().level(id, job)));
            }
            if (!self && here && soul == null) {
                menu.set(30, Menu.icon(Material.ENDER_PEARL, "Le rejoindre", "/tpa " + name), p -> run(p, "tpa " + name));
                menu.set(31, Menu.icon(Material.CHEST, "Échanger", "Il doit être à côté de toi"), p -> run(p, "trade " + name));
            }
            if (!self) menu.set(32, Menu.icon(Material.REDSTONE_TORCH, "Signaler", "Triche, insultes, bug exploité..."), p -> run(p, "signaler " + name));
            if (viewer.hasPermission("smp.staff")) menu.set(43, Menu.icon(Material.WRITABLE_BOOK, "Casier (staff)"), p -> run(p, "casier " + name));
            menu.open(viewer);
        });
    }

    private void run(Player player, String command) {
        player.closeInventory();
        // Un fantôme garde ses interdictions : un bouton ne doit pas les contourner.
        if (hardcore.registry().dead(player.getUniqueId()).isEmpty() && !Hidden.onDuty(player) || command.startsWith("signaler") || command.startsWith("casier")) {
            player.performCommand(command);
        }
    }

    private static String played(OfflinePlayer of, Statistic statistic) {
        return Travel.duration(of.getStatistic(statistic) * 50L);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        String name = String.join(" ", args);
        OfflinePlayer of = args.length == 0 ? player : hardcore.plugin().getServer().getPlayerExact(name);
        if (of == null) of = hardcore.plugin().getServer().getOfflinePlayerIfCached(name);
        if (of == null || of.getName() == null) player.sendMessage(hardcore.messages().get("staff-inconnu", "joueur", name));
        else open(player, of);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1 || !(sender instanceof Player viewer)) return List.of();
        return hardcore.plugin().getServer().getOnlinePlayers().stream().filter(p -> !Hidden.from(viewer, p)).map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
