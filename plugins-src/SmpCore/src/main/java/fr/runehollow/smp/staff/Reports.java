package fr.runehollow.smp.staff;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.util.Items;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Places;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Signalements : un menu suffit au joueur, et le staff les traite un par un. */
final class Reports {

    private static final long PAUSE = 60_000;
    private static final int LONGEST = 200;

    private final StaffModule module;
    private final Map<UUID, Long> last = new HashMap<>();

    Reports(StaffModule module) {
        this.module = module;
    }

    // ─── Signaler ───────────────────────────────────────────────────────

    void command(Player player, String[] args) {
        if (args.length == 0) {
            choose(player);
            return;
        }
        if (args[0].equalsIgnoreCase("bug") && args.length > 1) {
            send(player, null, String.join(" ", List.of(args).subList(1, args.length)));
            return;
        }
        StaffModule.Target target = module.target(player, args[0]);
        if (target == null) return;
        if (args.length == 1) reasons(player, target);
        else send(player, target, String.join(" ", List.of(args).subList(1, args.length)));
    }

    private void choose(Player player) {
        Menu menu = new Menu(54, "Signaler qui ?");
        int slot = 0;
        for (Player other : module.plugin().getServer().getOnlinePlayers()) {
            if (other.equals(player) || Hidden.from(player, other) || slot >= 45) continue;
            ItemStack head = Menu.icon(Material.PLAYER_HEAD, other.getName(), "Clique pour choisir");
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(other);
            head.setItemMeta(meta);
            menu.set(slot++, head, p -> reasons(p, new StaffModule.Target(other.getUniqueId(), other.getName())));
        }
        menu.set(49, Menu.icon(Material.REDSTONE, "Signaler un bug", "Tape /signaler bug, puis ta description"), p -> {
            p.closeInventory();
            p.sendMessage(module.messages().get("signalement-bug"));
        });
        menu.set(51, Menu.icon(Material.WRITABLE_BOOK, "Joueur déconnecté", "/signaler [joueur] [raison]"));
        menu.open(player);
    }

    private void reasons(Player player, StaffModule.Target target) {
        Menu menu = new Menu(27, "Signaler " + target.name());
        Object[][] choices = {{Material.DIAMOND_ORE, "Triche"}, {Material.PAPER, "Insultes"}, {Material.TNT, "Grief au spawn"},
                {Material.HOPPER, "Duplication ou bug exploité"}, {Material.OAK_SIGN, "Autre"}};
        int slot = 11;
        for (Object[] choice : choices) {
            String reason = (String) choice[1];
            menu.set(slot++, Menu.icon((Material) choice[0], reason, "Clique pour envoyer", "Avec détails : /signaler " + target.name() + " [raison]"), p -> {
                p.closeInventory();
                send(p, target, reason);
            });
        }
        menu.open(player);
    }

    private void send(Player player, StaffModule.Target target, String text) {
        long now = System.currentTimeMillis();
        if (now - last.getOrDefault(player.getUniqueId(), 0L) < PAUSE) {
            player.sendMessage(module.messages().get("signalement-attente"));
            return;
        }
        if (target != null && target.id().equals(player.getUniqueId())) return;
        String kept = text.length() > LONGEST ? text.substring(0, LONGEST) : text;
        String about = target == null ? "Bug" : target.name();
        module.attempts().run(player, () -> {
            module.store().report(player.getUniqueId(), player.getName(), target == null ? null : target.id(), about, kept, now,
                    Places.write(player.getLocation()));
            last.put(player.getUniqueId(), now);
            player.sendMessage(module.messages().get("signalement-envoye"));
            module.alert("smp.staff", module.messages().get("staff-signalement", "auteur", player.getName(), "joueur", about, "motif", kept));
        });
    }

    // ─── Traiter ────────────────────────────────────────────────────────

    void open(Player staff) {
        module.attempts().run(staff, () -> {
            List<Report> all = module.store().reports();
            Menu menu = new Menu(54, "Signalements (" + all.size() + ")");
            int slot = 0;
            for (Report report : all) {
                if (slot >= 45) break;
                menu.set(slot++, icon(report, "Clique pour traiter"), p -> show(p, report));
            }
            if (slot == 0) menu.set(22, Menu.icon(Material.LIME_DYE, "Rien à traiter"));
            menu.open(staff);
        });
    }

    private static ItemStack icon(Report report, String... more) {
        List<String> lore = new ArrayList<>(Items.wrap(report.text(), 42));
        lore.add("Par : " + report.authorName());
        lore.add("Le : " + HardcoreModule.date(report.at()));
        lore.add("Lieu : " + Places.readable(report.place()));
        if (!report.handler().isEmpty()) lore.add("Suivi par : " + report.handler());
        lore.addAll(List.of(more));
        return Menu.icon(report.target() == null ? Material.REDSTONE : report.handler().isEmpty() ? Material.PAPER : Material.FILLED_MAP,
                report.targetName(), lore.toArray(String[]::new));
    }

    private void show(Player staff, Report report) {
        Menu menu = new Menu(36, "Signalement " + report.id());
        menu.set(4, icon(report));
        menu.set(10, Menu.icon(Material.NAME_TAG, "Je m'en occupe", "Les autres le verront"), p -> module.attempts().run(p, () -> {
            module.store().handle(report.id(), p.getName());
            open(p);
        }));
        menu.set(12, Menu.icon(Material.ENDER_PEARL, "Aller sur place", "En mode staff seulement"), p -> {
            Location at = Places.read(report.place());
            if (!Hidden.onDuty(p) || at == null) p.sendMessage(module.messages().get("staff-mode-requis"));
            else Duty.go(p, at);
        });
        if (report.target() != null) {
            menu.set(14, Menu.icon(Material.WRITABLE_BOOK, "Casier de " + report.targetName()),
                    p -> module.sanctions().record(p, new StaffModule.Target(report.target(), report.targetName())));
        }
        menu.set(20, Menu.icon(Material.LIME_WOOL, "Résolu", "L'auteur sera remercié"), p -> close(p, report, true));
        menu.set(24, Menu.icon(Material.RED_WOOL, "Sans suite"), p -> close(p, report, false));
        menu.set(31, Menu.icon(Material.ARROW, "Retour"), this::open);
        menu.open(staff);
    }

    private void close(Player staff, Report report, boolean solved) {
        module.attempts().run(staff, () -> {
            if (module.store().close(report.id(), staff.getName() + (solved ? " : résolu" : " : sans suite"))) {
                Player author = module.plugin().getServer().getPlayer(report.author());
                if (author != null) author.sendMessage(module.messages().get(solved ? "signalement-resolu" : "signalement-sans-suite",
                        "joueur", report.targetName()));
            }
            open(staff);
        });
    }
}
