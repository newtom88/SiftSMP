package fr.runehollow.smp.ranking;

import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.collection.CollectionModule;
import fr.runehollow.smp.death.DeathModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.welcome.WelcomeModule;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** /classements : les dix meilleurs dans chaque domaine. */
public final class RankingModule implements TabExecutor {

    private static final int LIMIT = 10;

    /** "id" null pour un clan. */
    private record Row(UUID id, String name, String value) {
    }

    @FunctionalInterface
    private interface Source {
        List<Row> rows() throws SQLException;
    }

    private record Board(int slot, Material icon, String name, Source source) {
    }

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final List<Board> boards;

    public RankingModule(HardcoreModule hardcore, EconomyModule economy, JobModule jobs, ClanModule clans, DeathModule deaths,
                         CollectionModule collections, WelcomeModule welcome) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.boards = List.of(
                new Board(10, Material.GOLD_BLOCK, "Richesse", () -> economy.store().top(LIMIT).stream()
                        .map(a -> new Row(a.id(), a.name(), economy.format(a.balance()))).toList()),
                new Board(11, Material.IRON_PICKAXE, "Métiers", () -> jobs.book().totals(LIMIT).stream()
                        .map(e -> new Row(e.getKey(), name(e.getKey()), e.getValue() + " niveaux")).toList()),
                new Board(12, Material.CLOCK, "Plus longues vies", () -> deaths.longestLives(LIMIT).stream()
                        .map(d -> new Row(d.id(), d.name(), Travel.duration(d.lived() * 50))).toList()),
                new Board(14, Material.WHITE_BANNER, "Clans", () -> clans.registry().all().stream()
                        .sorted(Comparator.comparingInt((Clan c) -> clans.levels().level(c.id())).reversed()
                                .thenComparing(c -> -c.members().size())).limit(LIMIT)
                        .map(c -> new Row(null, "[" + c.tag() + "] " + c.name(), "niveau " + clans.levels().level(c.id())
                                + ", " + c.members().size() + " membre(s)")).toList()),
                new Board(15, Material.BOOKSHELF, "Collections", () -> collections.top(LIMIT).stream()
                        .map(e -> new Row(e.getKey(), name(e.getKey()), e.getValue() + " objets terminés")).toList()),
                new Board(16, Material.CHEST, "Assiduité", () -> welcome.bestStreaks(LIMIT).stream()
                        .map(s -> new Row(s.id(), name(s.id()), s.streak() + " jour(s) d'affilée")).toList()));
    }

    public void start() {
        Commands.register(hardcore.plugin(), this, "classements");
    }

    private String name(UUID id) {
        OfflinePlayer player = hardcore.plugin().getServer().getOfflinePlayer(id);
        return player.getName() == null ? "?" : player.getName();
    }

    private void open(Player player) {
        economy.attempt(player, () -> {
            Menu menu = new Menu(27, "Classements");
            for (Board board : boards) {
                List<Row> rows = board.source().rows();
                List<String> lore = new ArrayList<>();
                for (int i = 0; i < Math.min(3, rows.size()); i++) lore.add((i + 1) + ". " + rows.get(i).name() + " : " + rows.get(i).value());
                lore.add(rows.isEmpty() ? "Personne pour l'instant" : "Clique pour voir les " + LIMIT + " premiers");
                menu.set(board.slot(), Menu.icon(board.icon(), board.name(), lore.toArray(String[]::new)),
                        rows.isEmpty() ? null : p -> show(p, board, rows));
            }
            menu.open(player);
        });
    }

    private void show(Player player, Board board, List<Row> rows) {
        Menu menu = new Menu(36, board.name());
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            ItemStack icon = Menu.icon(row.id() == null ? Material.WHITE_BANNER : Material.PLAYER_HEAD, (i + 1) + ". " + row.name(), row.value());
            if (row.id() != null) {
                SkullMeta meta = (SkullMeta) icon.getItemMeta();
                meta.setOwningPlayer(hardcore.plugin().getServer().getOfflinePlayer(row.id()));
                icon.setItemMeta(meta);
            }
            // Deux lignes de cinq, centrées.
            menu.set(11 + i % 5 + i / 5 * 9, icon);
        }
        menu.set(31, Menu.icon(Material.ARROW, "Retour"), this::open);
        menu.open(player);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        open(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return List.of();
    }
}
