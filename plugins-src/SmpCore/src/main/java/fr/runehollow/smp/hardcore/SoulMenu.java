package fr.runehollow.smp.hardcore;

import fr.runehollow.smp.util.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;
import java.util.UUID;

/** Liste des morts et confirmation de résurrection. */
public final class SoulMenu {

    private static final int PER_PAGE = 45;
    private final HardcoreModule module;

    public SoulMenu(HardcoreModule module) {
        this.module = module;
    }

    public void open(Player player, int page) {
        List<Soul> dead = module.registry().allDead();
        if (dead.isEmpty()) {
            player.closeInventory();
            player.sendMessage(module.messages().get("aucun-mort"));
            return;
        }
        int pages = (dead.size() + PER_PAGE - 1) / PER_PAGE;
        int current = Math.clamp(page, 0, pages - 1);
        Menu menu = new Menu(54, "Royaume des morts (" + (current + 1) + "/" + pages + ")");
        int first = current * PER_PAGE;
        for (int i = first; i < Math.min(dead.size(), first + PER_PAGE); i++) {
            Soul soul = dead.get(i);
            menu.set(i - first, head(soul), p -> confirm(p, soul.id()));
        }
        if (current > 0) menu.set(45, Menu.icon(Material.ARROW, "Page précédente"), p -> open(p, current - 1));
        if (current < pages - 1) menu.set(53, Menu.icon(Material.ARROW, "Page suivante"), p -> open(p, current + 1));
        menu.open(player);
    }

    private void confirm(Player player, UUID id) {
        Soul soul = module.registry().dead(id).orElse(null);
        if (soul == null) {
            player.sendMessage(module.messages().get("plus-mort"));
            open(player, 0);
            return;
        }
        int cost = module.rules().cost(soul.revivals());
        Menu menu = new Menu(27, "Ramener " + soul.name() + " ?");
        menu.set(11, Menu.icon(Material.LIME_WOOL, "Ramener " + soul.name(),
                "Coût : " + cost + " Totem(s) d'âme", "Tu en as : " + module.totem().count(player)), p -> {
            p.closeInventory();
            module.payAndRevive(p, id);
        });
        menu.set(13, head(soul));
        menu.set(15, Menu.icon(Material.RED_WOOL, "Retour"), p -> open(p, 0));
        menu.open(player);
    }

    private ItemStack head(Soul soul) {
        ItemStack item = Menu.icon(Material.PLAYER_HEAD, soul.name(), soul.cause(),
                "Le " + HardcoreModule.date(soul.diedAt()), "Lieu : " + soul.place(),
                "Coût : " + module.rules().cost(soul.revivals()) + " Totem(s) d'âme");
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwningPlayer(module.plugin().getServer().getOfflinePlayer(soul.id()));
        item.setItemMeta(meta);
        return item;
    }
}
