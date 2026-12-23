package fr.runehollow.smp.staff;

import fr.runehollow.smp.look.Glyph;
import fr.runehollow.smp.util.Keys;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;

import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Grades et droits du staff. Les droits sont donnés à la connexion et retirés avec le grade. */
public final class Ranks implements Listener {

    /** Un opérateur passe au-dessus de tous les grades, la console au-dessus de tout. */
    private static final int OPERATOR = 10_000;

    private final StaffModule module;
    private final Map<UUID, String> given = new ConcurrentHashMap<>();
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
    private volatile Map<String, Rank> ranks = Map.of();

    Ranks(StaffModule module) {
        this.module = module;
    }

    void start() throws SQLException {
        load();
        given.putAll(module.store().ranks());
    }

    private void load() {
        var config = module.plugin().getConfig();
        Map<String, Rank> found = new LinkedHashMap<>();
        for (String key : Keys.of(config, "grades")) {
            String path = "grades." + key + ".";
            TextColor color = TextColor.fromHexString(String.valueOf(config.getString(path + "couleur")));
            String name = config.getString(path + "nom");
            found.put(key.toLowerCase(Locale.ROOT), new Rank(key.toLowerCase(Locale.ROOT), name == null ? key : name,
                    Glyph.find(String.valueOf(config.getString(path + "icone"))), color == null ? NamedTextColor.WHITE : color,
                    Math.clamp(config.getInt(path + "poids"), 1, OPERATOR - 1), config.getStringList(path + "droits")));
        }
        ranks = found;
    }

    Collection<Rank> all() {
        return ranks.values();
    }

    Rank find(String key) {
        return ranks.get(key.toLowerCase(Locale.ROOT));
    }

    /** null sans grade. Lisible depuis le thread du chat. */
    public Rank of(UUID player) {
        String key = given.get(player);
        return key == null ? null : ranks.get(key);
    }

    int weight(UUID player) {
        if (Bukkit.getOfflinePlayer(player).isOp()) return OPERATOR;
        Rank rank = of(player);
        return rank == null ? 0 : rank.weight();
    }

    int weight(CommandSender sender) {
        return sender instanceof Player player ? weight(player.getUniqueId()) : Integer.MAX_VALUE;
    }

    void set(UUID player, Rank rank) throws SQLException {
        module.store().rank(player, rank == null ? null : rank.key());
        if (rank == null) given.remove(player);
        else given.put(player, rank.key());
        Player online = module.plugin().getServer().getPlayer(player);
        if (online != null) apply(online);
    }

    private void apply(Player player) {
        PermissionAttachment old = attachments.remove(player.getUniqueId());
        if (old != null) player.removeAttachment(old);
        Rank rank = of(player.getUniqueId());
        if (rank != null) {
            PermissionAttachment attachment = player.addAttachment(module.plugin());
            List<String> known = module.plugin().getPluginMeta().getPermissions().stream().map(p -> p.getName()).toList();
            for (String permission : rank.permissions()) {
                // Seulement les droits de SmpCore : un grade ne peut pas donner /stop ou /op.
                if (permission.equals("*")) known.forEach(p -> attachment.setPermission(p, true));
                else if (known.contains(permission)) attachment.setPermission(permission, true);
                else module.plugin().getLogger().warning("config.yml, grades." + rank.key() + " : droit inconnu " + permission);
            }
            attachments.put(player.getUniqueId(), attachment);
        }
        player.updateCommands();
    }

    /** Avant les autres modules, qui peuvent déjà demander un droit. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        apply(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        attachments.remove(event.getPlayer().getUniqueId());
    }
}
