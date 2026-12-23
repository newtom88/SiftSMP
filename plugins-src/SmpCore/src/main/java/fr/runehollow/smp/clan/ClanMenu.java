package fr.runehollow.smp.clan;

import fr.runehollow.smp.util.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.UUID;
import java.util.stream.Collectors;

public final class ClanMenu {

    private static final long[] AMOUNTS = {100, 1_000, 10_000};
    private final ClanModule module;

    public ClanMenu(ClanModule module) {
        this.module = module;
    }

    public void open(Player viewer, Clan clan) {
        module.attempts().run(viewer, () -> {
            Menu menu = new Menu(54, "[" + clan.tag() + "] " + clan.name());
            boolean member = clan.member(viewer.getUniqueId()).isPresent();
            String allies = clan.allies().stream().flatMap(id -> module.registry().get(id).stream())
                    .map(Clan::name).sorted().collect(Collectors.joining(", "));
            menu.set(2, Menu.icon(Material.WHITE_BANNER, clan.name(), "Tag : " + clan.tag(),
                    "Vivants : " + clan.living(module::alive) + " sur " + clan.members().size()));
            menu.set(4, Menu.icon(Material.SHIELD, "Alliés", allies.isEmpty() ? "Aucun" : allies));
            // La banque ne regarde que les membres.
            if (member) {
                menu.set(6, Menu.icon(Material.GOLD_INGOT, "Banque",
                        module.economy().format(module.economy().store().balance(clan.id())),
                        "Clique pour déposer ou retirer"), p -> bank(p, clan.id()));
            }
            if (member) {
                int level = module.levels().level(clan.id());
                menu.set(11, Menu.icon(Material.EXPERIENCE_BOTTLE, "Niveau du clan : " + level, "Home, coffre, claims et places", "Clique pour voir"),
                        p -> module.levels().menu(p, clan));
                menu.set(13, Menu.icon(Material.RED_BED, "Home du clan", "Clique pour y aller"), p -> {
                    p.closeInventory();
                    module.levels().home(p, clan);
                });
                menu.set(15, Menu.icon(Material.CHEST, "Coffre commun", "Clique pour ouvrir"), p -> module.levels().chest(p, clan));
                menu.set(16, Menu.icon(Material.WRITABLE_BOOK, "Historique du coffre", "Qui a pris ou déposé quoi", "Clique pour voir"), p -> module.levels().history(p, clan));
            }
            int slot = 18;
            for (Clan.Member m : clan.ranked()) {
                if (slot >= 54) break;
                menu.set(slot++, head(m));
            }
            menu.open(viewer);
        });
    }

    private ItemStack head(Clan.Member member) {
        String state = !module.alive(member.id()) ? "Mort"
                : module.plugin().getServer().getPlayer(member.id()) != null ? "En ligne" : "Hors ligne";
        ItemStack item = Menu.icon(Material.PLAYER_HEAD, member.name(), member.role().label(), state);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwningPlayer(module.plugin().getServer().getOfflinePlayer(member.id()));
        item.setItemMeta(meta);
        return item;
    }

    private void bank(Player player, UUID id) {
        // Relu à chaque clic : le joueur a pu être exclu ou rétrogradé entre-temps.
        Clan clan = module.registry().of(player.getUniqueId()).filter(c -> c.id().equals(id)).orElse(null);
        if (clan == null) {
            player.closeInventory();
            return;
        }
        module.attempts().run(player, () -> {
            Menu menu = new Menu(27, "Banque de " + clan.name());
            menu.set(13, Menu.icon(Material.GOLD_INGOT, "Banque",
                    module.economy().format(module.economy().store().balance(id)),
                    "Ton argent : " + module.economy().format(module.economy().store().balance(player.getUniqueId())),
                    "Autre montant : /clan depot ou /clan retrait"));
            boolean officer = clan.member(player.getUniqueId()).orElseThrow().role().atLeast(Role.OFFICIER);
            for (int i = 0; i < AMOUNTS.length; i++) {
                long amount = AMOUNTS[i];
                menu.set(10 + i, Menu.icon(Material.LIME_WOOL, "Déposer " + module.economy().format(amount)), p -> {
                    move(p, id, amount, true);
                    bank(p, id);
                });
                if (officer) {
                    menu.set(14 + i, Menu.icon(Material.RED_WOOL, "Retirer " + module.economy().format(amount)), p -> {
                        move(p, id, amount, false);
                        bank(p, id);
                    });
                }
            }
            menu.set(22, Menu.icon(Material.BARRIER, "Retour"), p -> open(p, clan));
            menu.open(player);
        });
    }

    /** Dépôt pour tous, retrait à partir d'officier. Les droits sont revérifiés ici. */
    void move(Player player, UUID id, long amount, boolean deposit) {
        Clan clan = module.registry().of(player.getUniqueId()).filter(c -> c.id().equals(id)).orElse(null);
        if (clan == null || module.fighting(player)) return;
        if (!deposit && !clan.member(player.getUniqueId()).orElseThrow().role().atLeast(Role.OFFICIER)) {
            player.sendMessage(module.messages().get("clan-grade"));
            return;
        }
        module.attempts().run(player, () -> {
            UUID from = deposit ? player.getUniqueId() : id;
            UUID to = deposit ? id : player.getUniqueId();
            String text = module.economy().format(amount);
            if (module.economy().store().transfer(from, to, amount)) {
                module.tell(clan, module.messages().get(deposit ? "clan-depot" : "clan-retrait",
                        "joueur", player.getName(), "montant", text));
            } else {
                player.sendMessage(module.messages().get(deposit ? "pas-assez" : "clan-banque-vide", "montant", text));
            }
        });
    }

    void confirmDissolve(Player player, UUID id) {
        Menu menu = new Menu(27, "Dissoudre le clan ?");
        menu.set(11, Menu.icon(Material.RED_WOOL, "Dissoudre", "Définitif ! La banque te revient."), p -> {
            p.closeInventory();
            module.registry().of(p.getUniqueId()).filter(c -> c.id().equals(id))
                    .filter(c -> c.member(p.getUniqueId()).orElseThrow().role() == Role.CHEF)
                    .ifPresent(c -> module.dissolve(p, c));
        });
        menu.set(15, Menu.icon(Material.LIME_WOOL, "Annuler"), Player::closeInventory);
        menu.open(player);
    }
}
