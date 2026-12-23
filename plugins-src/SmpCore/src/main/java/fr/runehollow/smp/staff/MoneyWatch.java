package fr.runehollow.smp.staff;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.economy.EconomyStore;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Suit l'argent : une alerte quand quelqu'un en gagne trop en une heure, et /suivi pour savoir d'où il vient. */
final class MoneyWatch {

    private static final long HOUR = 3_600_000;

    private final StaffModule module;
    private final Map<UUID, Long> alerted = new HashMap<>();

    MoneyWatch(StaffModule module) {
        this.module = module;
    }

    void start() {
        var scheduler = module.plugin().getServer().getScheduler();
        scheduler.runTaskTimer(module.plugin(), this::check, 1200, 1200);
        // Le journal grossirait sans fin : un mois suffit pour trancher un litige.
        scheduler.runTaskTimer(module.plugin(), () -> module.attempts().run(null,
                () -> economy().store().purgeJournal(System.currentTimeMillis() - 30 * 24 * HOUR)), 400, 72_000);
    }

    private EconomyModule economy() {
        return module.economy();
    }

    private void check() {
        long limit = module.plugin().getConfig().getLong("alertes.argent-par-heure");
        if (limit <= 0) return;
        long now = System.currentTimeMillis();
        module.attempts().run(null, () -> {
            for (EconomyStore.Gain gain : economy().store().gains(now - HOUR, 20)) {
                if (gain.total() < limit || now - alerted.getOrDefault(gain.id(), 0L) < HOUR) continue;
                alerted.put(gain.id(), now);
                Map<String, Long> sources = economy().store().sources(gain.id(), now - HOUR);
                String main = sources.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("?");
                module.alert("smp.staff.suivi", module.messages().get("staff-argent", "joueur", gain.name(),
                        "montant", economy().format(gain.total()), "source", main));
            }
        });
    }

    /** args vides : le classement. Sinon la fiche d'un joueur. */
    boolean command(CommandSender sender, String[] args) {
        if (args.length > 1) return false;
        if (args.length == 1) {
            StaffModule.Target target = module.target(sender, args[0]);
            if (target != null) sheet(sender, target);
            return true;
        }
        long day = System.currentTimeMillis() - 24 * HOUR;
        module.attempts().run(sender, () -> {
            List<EconomyStore.Gain> gains = economy().store().gains(day, 45);
            EconomyStore.Flow flow = economy().store().flow(day);
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("En circulation : " + economy().format(flow.total()) + ", créé en 24 h : " + economy().format(flow.created())
                        + ", détruit : " + economy().format(flow.destroyed())));
                for (EconomyStore.Gain gain : gains) sender.sendMessage(Component.text(gain.name() + " : +" + economy().format(gain.total())));
                return;
            }
            Menu menu = new Menu(54, "Gains sur 24 h");
            int slot = 0;
            for (EconomyStore.Gain gain : gains) {
                ItemStack head = Menu.icon(Material.PLAYER_HEAD, gain.name(), "Gagné : " + economy().format(gain.total()),
                        "Possède : " + economy().format(economy().store().balance(gain.id())), "Clique pour le détail");
                SkullMeta meta = (SkullMeta) head.getItemMeta();
                meta.setOwningPlayer(Bukkit.getOfflinePlayer(gain.id()));
                head.setItemMeta(meta);
                menu.set(slot++, head, p -> sheet(p, new StaffModule.Target(gain.id(), gain.name())));
            }
            if (slot == 0) menu.set(22, Menu.icon(Material.BARRIER, "Aucun gain"));
            menu.set(49, Menu.icon(Material.GOLD_BLOCK, "En circulation : " + economy().format(flow.total()),
                    "Créé en 24 h : " + economy().format(flow.created()), "Détruit en 24 h : " + economy().format(flow.destroyed())));
            menu.open(player);
        });
        return true;
    }

    private void sheet(CommandSender sender, StaffModule.Target target) {
        module.attempts().run(sender, () -> {
            long now = System.currentTimeMillis();
            Map<String, Long> hour = economy().store().sources(target.id(), now - HOUR);
            Map<String, Long> day = economy().store().sources(target.id(), now - 24 * HOUR);
            List<EconomyStore.Line> lines = economy().store().journal(target.id(), 27);
            if (!(sender instanceof Player player)) {
                day.forEach((source, amount) -> sender.sendMessage(Component.text(source + " : +" + economy().format(amount))));
                return;
            }
            Menu menu = new Menu(54, "Argent de " + target.name());
            int slot = 0;
            for (EconomyStore.Line line : lines) {
                menu.set(slot++, Menu.icon(line.delta() > 0 ? Material.LIME_DYE : Material.RED_DYE, (line.delta() > 0 ? "+" : "-") + economy().format(Math.abs(line.delta())),
                        line.reason(), "Il y a " + fr.runehollow.smp.teleport.Travel.duration(now - line.at())));
            }
            menu.set(38, Menu.icon(Material.CLOCK, "Dernière heure", list(hour)));
            menu.set(42, Menu.icon(Material.SUNFLOWER, "Dernières 24 h", list(day)));
            menu.set(49, Menu.icon(Material.ARROW, "Retour"), p -> command(p, new String[0]));
            menu.open(player);
        });
    }

    private String[] list(Map<String, Long> sources) {
        List<String> lines = new ArrayList<>();
        sources.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(10)
                .forEach(e -> lines.add(e.getKey() + " : " + economy().format(e.getValue())));
        return lines.isEmpty() ? new String[]{"Aucun gain"} : lines.toArray(String[]::new);
    }
}
