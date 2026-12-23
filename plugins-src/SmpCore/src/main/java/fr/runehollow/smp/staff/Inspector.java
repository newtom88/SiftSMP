package fr.runehollow.smp.staff;

import fr.runehollow.smp.util.Items;
import fr.runehollow.smp.util.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Inventaire d'un joueur en direct. C'est une copie : cliquer ne prend rien, sauf avec le droit de confisquer. */
final class Inspector {

    private record View(Menu menu, Player target, boolean ender) {
    }

    private final StaffModule module;
    private final Map<UUID, View> views = new HashMap<>();

    Inspector(StaffModule module) {
        this.module = module;
    }

    void start() {
        module.plugin().getServer().getScheduler().runTaskTimer(module.plugin(), this::refresh, 10, 10);
    }

    void open(Player viewer, Player target, boolean ender) {
        if (!module.above(viewer, target.getUniqueId())) return;
        Menu menu = new Menu(54, (ender ? "Coffre de l'End : " : "") + target.getName());
        View view = new View(menu, target, ender);
        fill(viewer, view);
        menu.set(52, Menu.icon(ender ? Material.CHEST : Material.ENDER_CHEST, ender ? "Voir l'inventaire" : "Voir le coffre de l'End"),
                p -> {
                    if (target.isOnline()) open(p, target, !ender);
                });
        menu.set(53, Menu.icon(Material.WRITABLE_BOOK, "Casier"),
                p -> module.sanctions().record(p, new StaffModule.Target(target.getUniqueId(), target.getName())));
        menu.open(viewer);
        views.put(viewer.getUniqueId(), view);
    }

    /** Case du menu -> case de l'inventaire : le sac, puis la barre d'objets, puis l'armure et la main gauche. */
    private static int source(int slot) {
        if (slot < 27) return slot + 9;
        if (slot < 36) return slot - 27;
        return slot < 41 ? slot : -1;
    }

    private void fill(Player viewer, View view) {
        boolean take = viewer.hasPermission("smp.staff.confisquer");
        Inventory from = view.ender() ? view.target().getEnderChest() : view.target().getInventory();
        for (int slot = 0; slot < 45; slot++) {
            int at = view.ender() ? slot < from.getSize() ? slot : -1 : source(slot);
            ItemStack item = at < 0 ? null : from.getItem(at);
            boolean empty = item == null || item.isEmpty();
            // Un objet vide, et non null : sinon le menu y mettrait son cadre.
            ItemStack shown = empty ? ItemStack.empty() : item.clone();
            view.menu().set(slot, shown, empty || !take ? null : p -> confiscate(p, view, at, shown));
        }
    }

    private void confiscate(Player staff, View view, int at, ItemStack expected) {
        if (!view.target().isOnline() || !module.above(staff, view.target().getUniqueId())) return;
        Inventory from = view.ender() ? view.target().getEnderChest() : view.target().getInventory();
        // Il a pu bouger depuis l'affichage.
        if (!Objects.equals(from.getItem(at), expected)) return;
        module.attempts().run(staff, () -> {
            // Dans /hdv, et non dans le sac : en mode staff, le sac est vidé à la fin.
            module.economy().store().sendMail(staff.getUniqueId(), expected.serializeAsBytes());
            from.setItem(at, null);
            module.tell(module.messages().get("staff-confisque", "auteur", staff.getName(), "joueur", view.target().getName(),
                    "objet", expected.getAmount() + " x " + Items.readable(expected.getType())));
            fill(staff, view);
        });
    }

    private void refresh() {
        views.entrySet().removeIf(each -> {
            Player viewer = module.plugin().getServer().getPlayer(each.getKey());
            View view = each.getValue();
            if (viewer == null || viewer.getOpenInventory().getTopInventory().getHolder() != view.menu()) return true;
            if (!view.target().isOnline()) {
                viewer.closeInventory();
                return true;
            }
            fill(viewer, view);
            return false;
        });
    }
}
