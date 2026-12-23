package fr.runehollow.smp.staff;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Durations;
import fr.runehollow.smp.util.Items;
import fr.runehollow.smp.util.Menu;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Avertir, rendre muet, expulser, bannir, et l'historique de chacun. */
final class Sanctions implements Listener {

    private static final Set<String> TALK = Set.of("msg", "tell", "w", "me", "r", "reply", "cc", "teammsg", "tm", "say");

    private final StaffModule module;
    /** Lues depuis les threads du chat et de la connexion. */
    private final Map<UUID, Sanction> mutes = new ConcurrentHashMap<>();
    private final Map<UUID, Sanction> bans = new ConcurrentHashMap<>();

    Sanctions(StaffModule module) {
        this.module = module;
    }

    void start() throws SQLException {
        for (Sanction sanction : module.store().active(System.currentTimeMillis())) keep(sanction);
    }

    private void keep(Sanction sanction) {
        if (sanction.type() == Sanction.Type.MUTE) mutes.put(sanction.player(), sanction);
        if (sanction.type() == Sanction.Type.BAN) bans.put(sanction.player(), sanction);
    }

    private static String end(Sanction sanction) {
        return sanction.until() == 0 ? "définitif" : "jusqu'au " + HardcoreModule.date(sanction.until());
    }

    // ─── Prononcer ──────────────────────────────────────────────────────

    /** args : joueur, durée (muet et bannissement), motif. */
    boolean punish(CommandSender sender, Sanction.Type type, String[] args) {
        boolean timed = type == Sanction.Type.MUTE || type == Sanction.Type.BAN;
        int reasonAt = timed ? 2 : 1;
        if (args.length <= reasonAt) return false;
        long duration = 0;
        if (timed && !args[1].equalsIgnoreCase("perm")) {
            duration = Durations.parse(args[1]);
            if (duration < 0) return false;
        }
        StaffModule.Target target = module.target(sender, args[0]);
        if (target == null || !module.above(sender, target.id())) return true;
        Player online = module.plugin().getServer().getPlayer(target.id());
        if (type == Sanction.Type.KICK && online == null) {
            sender.sendMessage(module.messages().get("joueur-introuvable"));
            return true;
        }
        String reason = String.join(" ", List.of(args).subList(reasonAt, args.length));
        long now = System.currentTimeMillis();
        long until = duration == 0 ? 0 : now + duration;
        module.attempts().run(sender, () -> {
            if (timed) replace(target.id(), type, sender.getName());
            Sanction sanction = module.store().punish(target.id(), target.name(), type, reason, sender.getName(), now, until);
            keep(sanction);
            module.tell(module.messages().get("staff-sanction", "auteur", sender.getName(), "joueur", target.name(),
                    "type", type.label(), "duree", timed ? end(sanction) : "", "motif", reason));
            if (online == null) return;
            switch (type) {
                case WARN -> online.sendMessage(module.messages().get("sanction-warn", "motif", reason));
                case MUTE -> online.sendMessage(module.messages().get("sanction-mute", "duree", end(sanction), "motif", reason));
                case KICK -> online.kick(module.messages().get("sanction-kick", "motif", reason));
                case BAN -> online.kick(banned(sanction));
            }
        });
        return true;
    }

    /** Une nouvelle durée remplace l'ancienne. */
    private void replace(UUID player, Sanction.Type type, String by) throws SQLException {
        Sanction old = (type == Sanction.Type.MUTE ? mutes : bans).get(player);
        if (old != null) module.store().lift(old.id(), by);
    }

    private Component banned(Sanction sanction) {
        return module.messages().get("sanction-ban", "duree", end(sanction), "motif", sanction.reason());
    }

    boolean lift(CommandSender sender, Sanction.Type type, String[] args) {
        if (args.length != 1) return false;
        StaffModule.Target target = module.target(sender, args[0]);
        if (target == null) return true;
        Sanction active = (type == Sanction.Type.MUTE ? mutes : bans).get(target.id());
        if (active == null || !active.active(System.currentTimeMillis())) {
            sender.sendMessage(module.messages().get("sanction-aucune", "joueur", target.name()));
            return true;
        }
        lift(sender, active);
        return true;
    }

    private void lift(CommandSender sender, Sanction sanction) {
        if (!module.above(sender, sanction.player())) return;
        module.attempts().run(sender, () -> {
            module.store().lift(sanction.id(), sender.getName());
            (sanction.type() == Sanction.Type.MUTE ? mutes : bans).remove(sanction.player());
            module.tell(module.messages().get("staff-levee", "auteur", sender.getName(), "joueur", sanction.name(), "type", sanction.type().label()));
            Player online = module.plugin().getServer().getPlayer(sanction.player());
            if (online != null) online.sendMessage(module.messages().get("sanction-levee"));
        });
    }

    // ─── Appliquer ──────────────────────────────────────────────────────

    private Sanction active(Map<UUID, Sanction> list, UUID player) {
        Sanction sanction = list.get(player);
        return sanction != null && sanction.active(System.currentTimeMillis()) ? sanction : null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onLogin(AsyncPlayerPreLoginEvent event) {
        Sanction ban = active(bans, event.getUniqueId());
        if (ban != null) event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, banned(ban));
    }

    private boolean silenced(Player player) {
        Sanction mute = active(mutes, player.getUniqueId());
        if (mute == null) return false;
        player.sendMessage(module.messages().get("sanction-mute", "duree", end(mute), "motif", mute.reason()));
        return true;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (silenced(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (TALK.contains(StaffModule.commandName(event.getMessage())) && silenced(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSign(SignChangeEvent event) {
        if (silenced(event.getPlayer())) event.setCancelled(true);
    }

    // ─── Casier ─────────────────────────────────────────────────────────

    void record(CommandSender sender, StaffModule.Target target) {
        module.attempts().run(sender, () -> {
            List<Sanction> all = module.store().record(target.id());
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text(target.name() + " : " + all.size() + " sanction(s)"));
                for (Sanction s : all) sender.sendMessage(Component.text(HardcoreModule.date(s.at()) + " - " + s.type().label() + " - " + s.reason()));
                return;
            }
            long now = System.currentTimeMillis();
            Menu menu = new Menu(54, "Casier de " + target.name());
            int slot = 0;
            for (Sanction s : all) {
                if (slot >= 45) break;
                List<String> lore = new ArrayList<>(List.of("Le : " + HardcoreModule.date(s.at()), "Par : " + s.author()));
                lore.addAll(Items.wrap("Motif : " + s.reason(), 42));
                boolean active = s.active(now);
                if (s.type() == Sanction.Type.MUTE || s.type() == Sanction.Type.BAN) lore.add("Durée : " + end(s));
                if (!s.lifted().isEmpty()) lore.add("Levée par : " + s.lifted());
                boolean allowed = active && player.hasPermission(s.type() == Sanction.Type.BAN ? "smp.staff.ban" : "smp.staff.mute");
                if (allowed) lore.add("Clique pour lever");
                Material icon = switch (s.type()) {
                    case WARN -> Material.YELLOW_DYE;
                    case MUTE -> Material.NAME_TAG;
                    case KICK -> Material.LEATHER_BOOTS;
                    case BAN -> Material.IRON_BARS;
                };
                menu.set(slot++, Menu.icon(icon, s.type().label() + (active ? " (en cours)" : ""), lore.toArray(String[]::new)),
                        !allowed ? null : p -> {
                            lift(p, s);
                            record(p, target);
                        });
            }
            if (slot == 0) menu.set(22, Menu.icon(Material.LIME_DYE, "Casier vierge"));
            menu.open(player);
        });
    }

    /** Pour la fiche d'un joueur, côté staff. */
    static String summary(List<Sanction> all) {
        return all.isEmpty() ? "vierge" : all.size() + " sanction(s), la dernière : " + all.getFirst().type().label().toLowerCase(Locale.ROOT)
                + " il y a " + Travel.duration(System.currentTimeMillis() - all.getFirst().at());
    }
}
