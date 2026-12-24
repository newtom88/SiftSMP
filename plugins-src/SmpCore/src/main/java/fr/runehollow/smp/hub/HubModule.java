package fr.runehollow.smp.hub;

import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.race.Race;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.util.Menu;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;

/** /menu : toutes les commandes en boutons, pour ne rien avoir à taper sur téléphone ou console. */
public final class HubModule implements TabExecutor {

    /** "chat" : la réponse s'affiche dans le chat, il faut donc fermer le menu. */
    private record Button(int slot, Material icon, String name, String text, String command, boolean chat) {
    }

    private static final List<Button> BUTTONS = List.of(
            // Argent
            new Button(10, Material.EMERALD, "Boutique", "Acheter et vendre au serveur", "shop", false),
            new Button(11, Material.GOLD_BLOCK, "Hôtel de vente", "Annonces des joueurs, objets à récupérer", "hdv", false),
            new Button(12, Material.CHEST, "Boutiques de joueurs", "Leurs prix et leurs coordonnées", "boutiques", false),
            new Button(13, Material.SPAWNER, "Spawners", "Animaux, et d'autres selon tes métiers", "spawners", false),
            new Button(14, Material.GOLDEN_HELMET, "Classements", "Les meilleurs du serveur", "classements", false),
            new Button(15, Material.DIAMOND_SWORD, "Primes", "Les têtes mises à prix", "prime", false),
            new Button(16, Material.SKELETON_SKULL, "Mémorial", "Les morts et la plus longue vie", "memorial", false),
            // Progression
            new Button(19, Material.IRON_PICKAXE, "Métiers", "Niveaux et déblocages", "metier", false),
            new Button(20, Material.WRITABLE_BOOK, "Quêtes du jour", "Trois par jour, pour tes métiers", "metier quetes", false),
            new Button(21, Material.ENCHANTED_BOOK, "Enchantements", "Pour l'objet tenu en main", "enchants", false),
            new Button(22, Material.FILLED_MAP, "Histoire", "Les chapitres et l'objectif de clan", "quetes", false),
            new Button(23, Material.BOOKSHELF, "Collections", "Des bonus permanents à débloquer", "collections", false),
            new Button(24, Material.DRAGON_HEAD, "Ma race", "Pouvoir et arbre de compétences", "race", false),
            new Button(25, Material.OMINOUS_TRIAL_KEY, "Âmes", "Ramener un mort avec des totems", "ames", false),
            new Button(49, Material.ECHO_SHARD, "Après le dragon", "Contrats, Héraut du Vide et Éclats", "vide", false),
            new Button(48, Material.LODESTONE, "Avant-postes", "Lieux à capturer avec ton clan", "avantpostes", true),
            new Button(50, Material.FIRE_CHARGE, "Événement", "Ce qui se passe en ce moment", "evenement", true),
            // Déplacements et clans
            new Button(28, Material.RED_BED, "Mes homes", "Aller, créer, supprimer", "homes", false),
            new Button(29, Material.ENDER_PEARL, "Téléportation aléatoire", "Overworld, Nether, End", "rtp", false),
            new Button(31, Material.GRASS_BLOCK, "Spawn", "Zone protégée", "spawn", true),
            new Button(32, Material.SOUL_LANTERN, "Barre d'âme", "Passifs, sorts et seconde chance", "esprit", false),
            new Button(33, Material.WHITE_BANNER, "Mon clan", "Membres, banque, alliances", "clan", false),
            new Button(34, Material.NETHERITE_SWORD, "Guerres", "En cours et à venir", "guerre", true),
            // Divers
            new Button(37, Material.OBSIDIAN, "Dimensions", "Ouvertes ou fermées", "dimensions", true),
            new Button(38, Material.BARREL, "Largage", "Lieu du prochain coffre", "largage", true),
            new Button(39, Material.SUNFLOWER, "Récompense quotidienne", "Une par jour, de mieux en mieux", "recompense", false),
            new Button(40, Material.KNOWLEDGE_BOOK, "Guide", "Comprendre le serveur", "guide", false),
            new Button(41, Material.PAPER, "Règles", "À relire si besoin", "regles", false),
            new Button(42, Material.OAK_FENCE, "Claims", "Ceux du clan, et le contour de ce chunk", "claims", true),
            new Button(47, Material.HOPPER, "Échanger", "Avec un joueur à côté de toi", "trade", false),
            new Button(51, Material.REDSTONE_TORCH, "Signaler", "Un joueur ou un bug, au staff", "signaler", false),
            new Button(43, Material.PAINTING, "Tableau", "L'afficher ou le cacher", "tableau", true));

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final RaceModule races;
    private final ClanModule clans;

    public HubModule(HardcoreModule hardcore, EconomyModule economy, RaceModule races, ClanModule clans) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.races = races;
        this.clans = clans;
    }

    public void start() {
        // Un bouton lance une commande sans repasser par les interdictions : ni fantôme, ni joueur sans race.
        Menu.home(this::allowed, this::open);
        Commands.register(hardcore.plugin(), this, "menu");
    }

    private boolean allowed(Player player) {
        return !Hidden.onDuty(player) && races.race(player) != null && hardcore.registry().dead(player.getUniqueId()).isEmpty();
    }

    private void open(Player player) {
        hardcore.plugin().getServer().getScheduler().runTask(hardcore.plugin(), () -> {
            if (player.isOnline() && allowed(player)) show(player);
        });
    }

    private void show(Player player) {
        economy.attempt(player, () -> {
            Race race = races.race(player);
            Clan clan = clans.registry().of(player.getUniqueId()).orElse(null);
            Menu menu = new Menu(54, "SiftSMP");
            menu.set(4, portrait(player, "Ton argent : " + economy.format(economy.store().balance(player.getUniqueId())),
                    "Race : " + race.label(), "Clan : " + (clan == null ? "aucun" : clan.name()), "Clique pour voir ton profil"), p -> {
                if (allowed(p)) p.performCommand("profil");
            });
            for (Button button : BUTTONS) {
                menu.set(button.slot(), Menu.icon(button.icon(), button.name(), button.text(), "/" + button.command()),
                        p -> run(p, button));
            }
            menu.set(30, Menu.icon(Material.PLAYER_HEAD, "Rejoindre un joueur", "Ou le faire venir", "/tpa et /tpahere"), this::players);
            // Ce coin n'a pas besoin de renvoyer ici.
            menu.set(45, Menu.icon(Material.BARRIER, "Fermer"), Player::closeInventory);
            menu.open(player);
        });
    }

    private void run(Player player, Button button) {
        if (!allowed(player)) return;
        boolean noClan = button.command().equals("clan") && clans.registry().of(player.getUniqueId()).isEmpty();
        if (button.chat() || noClan) player.closeInventory();
        player.performCommand(button.command());
    }

    private static ItemStack portrait(Player of, String... lore) {
        ItemStack head = Menu.icon(Material.PLAYER_HEAD, of.getName(), lore);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(of);
        head.setItemMeta(meta);
        return head;
    }

    // ─── Rejoindre un joueur ────────────────────────────────────────────

    private void players(Player player) {
        Menu menu = new Menu(54, "Joueurs en ligne");
        int slot = 0;
        for (Player other : hardcore.plugin().getServer().getOnlinePlayers()) {
            if (other.equals(player) || Hidden.from(player, other) || !allowed(other) || slot >= 45) continue;
            menu.set(slot++, portrait(other, "Clique pour choisir"), p -> ask(p, other.getName()));
        }
        if (slot == 0) menu.set(22, Menu.icon(Material.BARRIER, "Personne d'autre en ligne"));
        menu.set(49, Menu.icon(Material.ARROW, "Retour"), this::open);
        menu.open(player);
    }

    private void ask(Player player, String name) {
        Menu menu = new Menu(27, name);
        menu.set(11, Menu.icon(Material.ENDER_PEARL, "Le rejoindre", "/tpa"), p -> send(p, "tpa " + name));
        menu.set(15, Menu.icon(Material.ENDER_EYE, "Le faire venir", "/tpahere"), p -> send(p, "tpahere " + name));
        menu.set(22, Menu.icon(Material.ARROW, "Retour"), this::players);
        menu.open(player);
    }

    private void send(Player player, String command) {
        player.closeInventory();
        if (allowed(player)) player.performCommand(command);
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
