package fr.runehollow.smp.claim;

import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.Role;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.List;
import java.util.UUID;

public final class ClaimCommands implements TabExecutor {

    private final ClaimModule module;

    public ClaimCommands(ClaimModule module) {
        this.module = module;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        Clan clan = module.clans().registry().of(player.getUniqueId()).orElse(null);
        if (command.getName().equals("claim") && args.length == 1 && args[0].equalsIgnoreCase("admin")
                && player.hasPermission("smp.admin")) {
            say(player, module.toggleBypass(player) ? "claim-admin-actif" : "claim-admin-inactif");
            return true;
        }
        if (args.length > 0) return false;
        switch (command.getName()) {
            case "claim" -> claim(player, clan);
            case "unclaim" -> unclaim(player, clan);
            default -> list(player, clan);
        }
        return true;
    }

    private void say(Player player, String key, Object... pairs) {
        player.sendMessage(module.messages().get(key, pairs));
    }

    private boolean officer(Player player, Clan clan) {
        if (clan == null) {
            say(player, "clan-aucun");
            return false;
        }
        if (clan.member(player.getUniqueId()).orElseThrow().role().atLeast(Role.OFFICIER)) return true;
        say(player, "clan-grade");
        return false;
    }

    private void claim(Player player, Clan clan) {
        if (!officer(player, clan)) return;
        Chunk chunk = player.getLocation().getChunk();
        UUID owner = module.registry().owner(ClaimModule.spot(chunk));
        int limit = module.limit(clan);
        if (owner != null) {
            if (owner.equals(clan.id())) say(player, "claim-deja-toi");
            else say(player, "claim-deja-pris", "clan", name(owner));
        } else if (module.inCombat(player)) {
            say(player, "claim-combat");
        } else if (module.nearSpawn(chunk)) {
            say(player, "claim-spawn");
        } else if (module.registry().of(clan.id()).size() >= limit) {
            say(player, "claim-limite", "max", limit);
        } else {
            module.attempts().run(player, () -> {
                if (!module.registry().claim(ClaimModule.spot(chunk), clan.id(), limit, System.currentTimeMillis())) return;
                module.clans().tell(clan, module.messages().get("claim-fait", "joueur", player.getName(),
                        "nombre", module.registry().of(clan.id()).size(), "max", limit,
                        "x", chunk.getX() * 16 + 8, "z", chunk.getZ() * 16 + 8));
                border(player, chunk);
            });
        }
    }

    private void unclaim(Player player, Clan clan) {
        Claim.Spot spot = ClaimModule.spot(player.getLocation());
        UUID owner = module.registry().owner(spot);
        if (owner != null && module.bypasses(player)) {
            module.attempts().run(player, () -> {
                module.registry().release(spot);
                say(player, "claim-libere-admin", "clan", name(owner));
            });
            return;
        }
        if (!officer(player, clan)) return;
        if (!clan.id().equals(owner)) {
            say(player, "claim-pas-toi");
            return;
        }
        module.attempts().run(player, () -> {
            module.registry().release(spot);
            module.clans().tell(clan, module.messages().get("claim-retire", "joueur", player.getName(),
                    "nombre", module.registry().of(clan.id()).size(), "max", module.limit(clan)));
        });
    }

    private void list(Player player, Clan clan) {
        if (clan == null) {
            say(player, "clan-aucun");
            return;
        }
        List<Claim> claims = module.registry().of(clan.id());
        say(player, "claim-liste-titre", "nombre", claims.size(), "max", module.limit(clan));
        for (Claim claim : claims) {
            say(player, "claim-liste", "monde", claim.spot().world(),
                    "x", claim.spot().x() * 16 + 8, "z", claim.spot().z() * 16 + 8);
        }
        border(player, player.getLocation().getChunk());
    }

    private String name(UUID clan) {
        return module.clans().registry().get(clan).map(Clan::name).orElse("?");
    }

    /** Dessine le contour du chunk pendant 10 secondes, pour ce joueur seulement. */
    private void border(Player player, Chunk chunk) {
        int x = chunk.getX() * 16;
        int z = chunk.getZ() * 16;
        new BukkitRunnable() {
            private int left = 20;

            @Override
            public void run() {
                if (left-- == 0 || !player.isOnline() || !player.getWorld().equals(chunk.getWorld())) {
                    cancel();
                    return;
                }
                double y = player.getLocation().getY() + 1;
                for (int i = 0; i <= 16; i += 2) {
                    for (double[] at : new double[][]{{x + i, z}, {x + i, z + 16}, {x, z + i}, {x + 16, z + i}}) {
                        player.spawnParticle(Particle.HAPPY_VILLAGER, new Location(chunk.getWorld(), at[0], y, at[1]), 1, 0, 0, 0, 0);
                    }
                }
            }
        }.runTaskTimer(module.plugin(), 0, 10);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        boolean admin = command.getName().equals("claim") && args.length == 1 && sender.hasPermission("smp.admin");
        return admin && "admin".startsWith(args[0].toLowerCase()) ? List.of("admin") : List.of();
    }
}
