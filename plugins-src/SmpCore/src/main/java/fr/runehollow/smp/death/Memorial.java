package fr.runehollow.smp.death;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Floating;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.sql.SQLException;
import java.util.List;

/** Les morts du serveur : un menu, et un texte flottant qu'un admin pose au spawn. */
final class Memorial {

    private final DeathModule module;
    private final Floating floating;

    Memorial(DeathModule module) {
        this.module = module;
        this.floating = new Floating(module.plugin(), "memorial");
    }

    void start() {
        module.plugin().getServer().getScheduler().runTaskTimer(module.plugin(), this::refresh, 200, 200);
    }

    void open(Player player) {
        module.attempts().run(player, () -> {
            Menu menu = new Menu(54, "Mémorial");
            int slot = 0;
            for (DeathStore.Death death : module.store().lastDeaths(45)) {
                ItemStack head = Menu.icon(Material.PLAYER_HEAD, death.name(), death.cause(),
                        "Le " + HardcoreModule.date(death.at()), "A vécu " + lived(death));
                SkullMeta meta = (SkullMeta) head.getItemMeta();
                meta.setOwningPlayer(module.plugin().getServer().getOfflinePlayer(death.id()));
                head.setItemMeta(meta);
                menu.set(slot++, head);
            }
            DeathStore.Death best = module.store().longestLife().orElse(null);
            menu.set(48, Menu.icon(Material.SKELETON_SKULL, "Morts au total : " + module.store().deathCount()));
            menu.set(50, best == null ? Menu.icon(Material.CLOCK, "Aucune mort pour l'instant")
                    : Menu.icon(Material.CLOCK, "Plus longue vie : " + best.name(), lived(best)));
            menu.open(player);
        });
    }

    private static String lived(DeathStore.Death death) {
        return Travel.duration(death.lived() * 50);
    }

    // ─── Texte au spawn ─────────────────────────────────────────────────

    void place(Player admin) {
        module.attempts().run(admin, () -> {
            floating.text(admin.getLocation().add(0, 2, 0), "memorial", text());
            admin.sendMessage(module.messages().get("memorial-pose"));
        });
    }

    void remove(Player admin) {
        floating.remove(admin.getLocation(), "memorial");
        admin.sendMessage(module.messages().get("memorial-retire"));
    }

    void refresh() {
        module.attempts().run(null, () -> {
            Component text = null;
            var spawn = module.plugin().getServer().getWorlds().getFirst();
            for (TextDisplay display : spawn.getEntitiesByClass(TextDisplay.class)) {
                if (floating.id(display) == null) continue;
                if (text == null) text = text();
                if (!text.equals(display.text())) display.text(text);
            }
        });
    }

    private Component text() throws SQLException {
        Component text = Component.text("☠ MÉMORIAL ☠", NamedTextColor.RED);
        List<DeathStore.Death> deaths = module.store().lastDeaths(8);
        if (deaths.isEmpty()) text = text.append(Component.newline()).append(Component.text("Personne n'est encore tombé.", NamedTextColor.GRAY));
        for (DeathStore.Death death : deaths) {
            text = text.append(Component.newline()).append(Component.text(death.name(), NamedTextColor.WHITE))
                    .append(Component.text(" - a vécu " + lived(death), NamedTextColor.GRAY));
        }
        DeathStore.Death best = module.store().longestLife().orElse(null);
        if (best != null) {
            text = text.append(Component.newline()).append(Component.newline())
                    .append(Component.text("Record : " + best.name() + ", " + lived(best), NamedTextColor.GOLD));
        }
        return text.append(Component.newline()).append(Component.text(module.store().deathCount() + " mort(s)", NamedTextColor.DARK_GRAY));
    }
}
