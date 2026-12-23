package fr.runehollow.smp.war;

import fr.runehollow.smp.claim.ClaimModule;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Floating;
import fr.runehollow.smp.util.Messages;
import fr.runehollow.smp.util.Places;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.stream.Stream;

/** Lieux fixes à capturer. Le clan qui en tient un touche un revenu tant qu'un de ses membres joue. */
public final class OutpostModule implements TabExecutor {

    private record Post(Location at, Outpost state) {
    }

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final ClanModule clans;
    private final ClaimModule claims;
    private final Attempts attempts;
    private final Floating floating;
    private final File file;
    private final Map<String, Post> posts = new LinkedHashMap<>();
    private final Set<String> searching = new java.util.HashSet<>();
    /** Texte déjà affiché au-dessus de chacun. */
    private final Map<String, Component> shown = new HashMap<>();
    private int seconds;

    public OutpostModule(HardcoreModule hardcore, EconomyModule economy, ClanModule clans, ClaimModule claims) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.clans = clans;
        this.claims = claims;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.floating = new Floating(hardcore.plugin(), "avant_poste");
        this.file = new File(hardcore.plugin().getDataFolder(), "avant-postes.yml");
    }

    private int config(String key) {
        return Math.max(0, plugin().getConfig().getInt("avant-postes." + key));
    }

    public void start() {
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(file);
        for (String name : saved.getKeys(false)) {
            Location at = Places.read(saved.getString(name + ".lieu", ""));
            String owner = saved.getString(name + ".clan", "");
            // Un clan disparu ne tient plus rien.
            UUID clan = owner.isEmpty() ? null : clans.registry().get(UUID.fromString(owner)).map(Clan::id).orElse(null);
            if (at != null) posts.put(name, new Post(at, new Outpost(clan, saved.getLong(name + ".treve"))));
        }
        claims.reserve(spot -> posts.values().stream().anyMatch(p -> p.at().getWorld().getName().equals(spot.world())
                && Math.abs((p.at().getBlockX() >> 4) - spot.x()) <= 1 && Math.abs((p.at().getBlockZ() >> 4) - spot.z()) <= 1));
        clans.onGone(clan -> {
            posts.values().stream().filter(p -> clan.equals(p.state().owner())).forEach(p -> p.state().release());
            save();
        });
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::tick, 100, 20);
        Commands.register(plugin(), this, "avantpostes");
    }

    private void save() {
        YamlConfiguration saved = new YamlConfiguration();
        posts.forEach((name, post) -> {
            saved.set(name + ".lieu", Places.write(post.at()));
            saved.set(name + ".clan", post.state().owner() == null ? "" : post.state().owner().toString());
            saved.set(name + ".treve", post.state().safeUntil());
        });
        try {
            saved.save(file);
        } catch (IOException e) {
            plugin().getLogger().log(Level.SEVERE, "avant-postes.yml non enregistré", e);
        }
    }

    // ─── Création ───────────────────────────────────────────────────────

    /** Ceux du config.yml qui n'ont pas encore de lieu en reçoivent un au hasard, loin du spawn et hors des claims. */
    private void complete() {
        World world = SpotFinder.world(World.Environment.NORMAL);
        if (world == null) return;
        for (String name : plugin().getConfig().getStringList("avant-postes.noms")) {
            if (posts.containsKey(name) || !searching.add(name)) continue;
            SpotFinder.search(world, config("rayon-min"), Math.max(config("rayon-min") + 1, config("rayon-max")), 40, SafeSpot::find, at -> {
                searching.remove(name);
                if (at != null) build(name, at);
            });
            // Un à la fois : ils ne doivent pas tomber au même endroit.
            return;
        }
    }

    private void build(String name, Location at) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx * dx + dz * dz > 10) continue;
                Block floor = at.getBlock().getRelative(dx, -1, dz);
                floor.setType(dx * dx + dz * dz > 5 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.CHISELED_POLISHED_BLACKSTONE, false);
                for (int up = 1; up <= 4; up++) floor.getRelative(0, up, 0).setType(Material.AIR, false);
            }
        }
        at.getBlock().setType(Material.LODESTONE);
        at.getBlock().getRelative(0, 1, 0).setType(Material.SOUL_LANTERN);
        Location center = at.getBlock().getLocation().add(0.5, 0, 0.5);
        posts.put(name, new Post(center, new Outpost(null, 0)));
        save();
        plugin().getLogger().info("Avant-poste " + name + " créé en " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ());
    }

    // ─── Capture ────────────────────────────────────────────────────────

    private void tick() {
        if (!plugin().getConfig().getBoolean("avant-postes.actif")) return;
        seconds++;
        if (seconds % 5 == 0) complete();
        long now = System.currentTimeMillis();
        int radius = Math.max(3, config("rayon"));
        int needed = Math.max(10, config("capture"));
        posts.forEach((name, post) -> {
            Chunk chunk = post.at().isChunkLoaded() ? post.at().getChunk() : null;
            if (chunk == null) return;
            UUID alone = Presence.alone(Presence.clans(hardcore, clans, post.at(), radius));
            UUID before = post.state().owner();
            switch (post.state().tick(alone, needed, now, config("treve") * 60_000L)) {
                case CAPTURED -> {
                    save();
                    plugin().getServer().broadcast(messages().get("avant-poste-pris", "clan", clan(alone), "nom", name));
                    if (before != null) clans.registry().get(before).ifPresent(c -> clans.tell(c, messages().get("avant-poste-perdu", "nom", name)));
                }
                case PROGRESS -> {
                    int held = post.state().held();
                    for (Player player : post.at().getNearbyPlayers(radius)) {
                        ActionBar.show(player, messages().get("avant-poste-capture", "nom", name, "pourcent", 100 * held / needed));
                    }
                    if (held == 5 && before != null) {
                        clans.registry().get(before).ifPresent(c -> clans.tell(c, messages().get("avant-poste-attaque", "nom", name, "clan", clan(alone))));
                    }
                }
                default -> { }
            }
            Presence.draw(post.at(), radius, post.state().owner() == null ? Particle.HAPPY_VILLAGER : Particle.SOUL_FIRE_FLAME);
            label(name, post, now);
        });
        int interval = Math.max(1, config("intervalle")) * 60;
        if (seconds % interval == 0) pay();
    }

    private String clan(UUID id) {
        return id == null ? "personne" : clans.registry().get(id).map(Clan::name).orElse("personne");
    }

    private void label(String name, Post post, long now) {
        Component text = Component.text("⚑ " + name, NamedTextColor.GOLD).appendNewline()
                .append(Component.text(post.state().owner() == null ? "Libre" : clan(post.state().owner()), NamedTextColor.WHITE)).appendNewline()
                .append(now < post.state().safeUntil() ? Component.text("Trêve", NamedTextColor.AQUA) : Component.text("À capturer", NamedTextColor.RED));
        if (text.equals(shown.put(name, text))) return;
        Location at = post.at().clone().add(0, 3, 0);
        floating.remove(at, name);
        floating.text(at, name, text);
    }

    /** Rien pour un clan absent : l'avant-poste récompense ceux qui jouent. */
    private void pay() {
        int income = config("revenu");
        Map<UUID, Integer> held = new HashMap<>();
        for (Post post : posts.values()) if (post.state().owner() != null) held.merge(post.state().owner(), 1, Integer::sum);
        held.forEach((id, count) -> clans.registry().get(id).ifPresent(clan -> {
            boolean playing = clan.members().stream().anyMatch(m -> plugin().getServer().getPlayer(m.id()) != null
                    && hardcore.registry().dead(m.id()).isEmpty());
            if (!playing || income == 0) return;
            long amount = (long) income * count;
            attempts.run(null, () -> {
                economy.store().change(id, amount, "avant-poste");
                clans.tell(clan, messages().get("avant-poste-revenu", "montant", economy.format(amount), "nombre", count));
            });
        }));
    }

    // ─── /avantpostes ───────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (posts.isEmpty()) sender.sendMessage(messages().get("avant-poste-aucun"));
            long now = System.currentTimeMillis();
            posts.forEach((name, post) -> sender.sendMessage(messages().get("avant-poste-ligne", "nom", name, "x", post.at().getBlockX(),
                    "z", post.at().getBlockZ(), "clan", clan(post.state().owner()),
                    "treve", now < post.state().safeUntil() ? "trêve " + Travel.duration(post.state().safeUntil() - now) : "à capturer")));
            return true;
        }
        if (!sender.hasPermission("smp.admin") || args.length != 2) return false;
        String name = args[1];
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "definir" -> {
                if (!(sender instanceof Player player)) return false;
                forget(name);
                build(name, player.getLocation());
            }
            case "retirer" -> {
                if (!posts.containsKey(name)) return false;
                forget(name);
                save();
            }
            default -> {
                return false;
            }
        }
        onCommand(sender, command, label, new String[0]);
        return true;
    }

    private void forget(String name) {
        Post old = posts.remove(name);
        shown.remove(name);
        if (old != null) floating.remove(old.at().clone().add(0, 3, 0), name);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("smp.admin")) return List.of();
        Stream<String> options = args.length == 1 ? Stream.of("definir", "retirer") : args.length == 2 ? posts.keySet().stream() : Stream.empty();
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }

    private Messages messages() {
        return hardcore.messages();
    }
}
