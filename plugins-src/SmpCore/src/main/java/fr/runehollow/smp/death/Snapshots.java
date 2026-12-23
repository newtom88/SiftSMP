package fr.runehollow.smp.death;

import fr.runehollow.smp.hardcore.Soul;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.util.Kit;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Places;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.sql.SQLException;
import java.util.Base64;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Photo de tout ce qu'un joueur perd en mourant, prise juste avant. /rez peut lui en rendre une partie ou la totalité. */
public final class Snapshots implements Listener {

    /** Dans l'ordre où elles sont rendues : la race d'abord, car des ailes prennent la place du plastron. */
    public enum Part {
        RACE("Race et compétences", Material.DRAGON_HEAD),
        STUFF("Affaires", Material.CHEST),
        XP("Niveaux d'XP", Material.EXPERIENCE_BOTTLE),
        ARGENT("Argent", Material.GOLD_INGOT),
        VENTES("Ventes et objets de /hdv", Material.BARREL),
        AMES("Barre d'âme", Material.SOUL_LANTERN),
        POSITION("Retour sur le lieu de sa mort", Material.COMPASS);

        private final String label;
        private final Material icon;

        Part(String label, Material icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    /** Ce qu'un module sait enregistrer et rendre. save peut retourner null : rien à garder. */
    public interface Keeper {
        String save(Player player) throws SQLException;

        void restore(Player player, String saved) throws SQLException;
    }

    private final DeathModule module;
    private final Map<Part, Keeper> keepers = new EnumMap<>(Part.class);
    private Predicate<ItemStack> kept = item -> true;

    Snapshots(DeathModule module) {
        this.module = module;
        keep(Part.STUFF, new Keeper() {
            @Override
            public String save(Player player) {
                Kit kit = Kit.of(player, kept);
                return kit.count() == 0 ? null : kit.slots() + "|" + Base64.getEncoder().encodeToString(kit.items());
            }

            @Override
            public void restore(Player player, String saved) {
                String[] parts = saved.split("\\|");
                new Kit(parts[0], Base64.getDecoder().decode(parts[1])).give(player);
            }
        });
        keep(Part.XP, new Keeper() {
            @Override
            public String save(Player player) {
                return player.getLevel() == 0 ? null : player.getLevel() + ";" + player.getExp();
            }

            @Override
            public void restore(Player player, String saved) {
                String[] parts = saved.split(";");
                player.setLevel(Integer.parseInt(parts[0]));
                player.setExp(Math.clamp(Float.parseFloat(parts[1]), 0f, 1f));
            }
        });
        keep(Part.POSITION, new Keeper() {
            @Override
            public String save(Player player) {
                return player.getY() < player.getWorld().getMinHeight() ? null : Places.write(player.getLocation());
            }

            @Override
            public void restore(Player player, String saved) {
                Location safe = near(Places.read(saved));
                if (safe == null) player.sendMessage(module.messages().get("rez-lieu-dangereux"));
                else player.teleport(safe);
            }
        });
    }

    public void keep(Part part, Keeper keeper) {
        keepers.put(part, keeper);
    }

    /** Objets à ne pas photographier, comme les ailes de Phantom : la race les redonne. */
    public void only(Predicate<ItemStack> items) {
        kept = items;
    }

    /** L'endroit sûr le plus proche en montant, null s'il n'y en a pas. */
    private static Location near(Location death) {
        if (death == null) return null;
        for (int up = 0; up <= 12; up++) {
            for (int side = 0; side <= 4; side++) {
                for (int dx = -side; dx <= side; dx++) {
                    for (int dz = -side; dz <= side; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != side) continue;
                        Block feet = death.getBlock().getRelative(dx, up, dz);
                        if (!SafeSpot.landing(feet)) continue;
                        Location at = feet.getLocation().add(0.5, 0, 0.5);
                        at.setYaw(death.getYaw());
                        return at;
                    }
                }
            }
        }
        return null;
    }

    // ─── À la mort ──────────────────────────────────────────────────────

    /** Après les morts annulées (LOWEST, LOW), avant tout ce qui efface (HIGHEST, MONITOR). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        module.attempts().run(null, () -> {
            Map<Part, String> parts = new EnumMap<>(Part.class);
            for (Map.Entry<Part, Keeper> each : keepers.entrySet()) {
                String saved = each.getValue().save(player);
                if (saved != null) parts.put(each.getKey(), saved);
            }
            module.store().snapshot(player.getUniqueId(), System.currentTimeMillis(), names(parts));
        });
    }

    private static Map<String, String> names(Map<Part, String> parts) {
        return parts.entrySet().stream().collect(Collectors.toMap(e -> e.getKey().name(), Map.Entry::getValue));
    }

    // ─── /rez ───────────────────────────────────────────────────────────

    /** La console n'a pas de menu : "vie" ramène seulement, "tout" rend tout. */
    void rez(CommandSender sender, Soul soul, String mode) {
        module.attempts().run(sender, () -> {
            DeathStore.Snapshot snapshot = module.store().snapshot(soul.id(), soul.diedAt()).orElse(null);
            Set<Part> available = EnumSet.noneOf(Part.class);
            if (snapshot != null) for (Part part : Part.values()) if (snapshot.parts().containsKey(part.name())) available.add(part);
            if (mode.equals("vie")) revive(sender, soul, snapshot, EnumSet.noneOf(Part.class));
            else if (mode.equals("tout") || !(sender instanceof Player)) revive(sender, soul, snapshot, available);
            else open((Player) sender, soul, snapshot, available, EnumSet.copyOf(available));
        });
    }

    private void open(Player staff, Soul soul, DeathStore.Snapshot snapshot, Set<Part> available, Set<Part> chosen) {
        Menu menu = new Menu(36, "Ramener " + soul.name());
        menu.set(4, Menu.icon(Material.SKELETON_SKULL, soul.name(), "Cause : " + soul.cause(), "Lieu : " + soul.place(),
                "Tombe : " + module.graves().describe(soul.id(), soul.diedAt()),
                snapshot == null ? "Il faut une mort plus récente pour rendre ses affaires" : "Choisis ce que tu lui rends"));
        int slot = 10;
        for (Part part : Part.values()) {
            boolean there = available.contains(part);
            boolean on = chosen.contains(part);
            String state = !there ? "Rien à rendre" : on ? "Sera rendu !" : "Ne sera pas rendu";
            String warning = part == Part.STUFF && there ? "Vide sa tombe, sans reprendre ce qui a déjà été pris" : "";
            menu.set(slot++, Menu.icon(!there ? Material.GRAY_DYE : on ? part.icon : Material.RED_DYE, part.label,
                    warning.isEmpty() ? new String[]{state} : new String[]{state, warning}), !there ? null : p -> {
                if (!chosen.remove(part)) chosen.add(part);
                open(p, soul, snapshot, available, chosen);
            });
        }
        menu.set(31, Menu.icon(Material.LIME_WOOL, "Ramener à la vie", "Gratuit, et annoncé à tous"), p -> {
            p.closeInventory();
            revive(p, soul, snapshot, chosen);
        });
        menu.open(staff);
    }

    /** Le choix est noté d'abord : hors ligne, le joueur retrouvera tout en revenant. */
    private void revive(CommandSender sender, Soul soul, DeathStore.Snapshot snapshot, Set<Part> chosen) {
        if (module.hardcore().registry().dead(soul.id()).isEmpty()) {
            sender.sendMessage(module.messages().get("plus-mort"));
            return;
        }
        module.attempts().run(sender, () -> {
            if (snapshot != null) module.store().pending(snapshot.id(), chosen.stream().map(Enum::name).collect(Collectors.joining(",")));
            if (!module.hardcore().revive(soul, sender.getName(), false)) {
                if (snapshot != null) module.store().pending(snapshot.id(), "");
                sender.sendMessage(module.messages().get("erreur"));
                return;
            }
            // Sinon le même stuff existerait deux fois.
            if (chosen.contains(Part.STUFF)) module.graves().empty(soul.id(), soul.diedAt());
        });
    }

    /** Au retour à la vie, connecté ou plus tard. */
    void restore(Player player) {
        module.attempts().run(player, () -> {
            DeathStore.Snapshot snapshot = module.store().pendingOf(player.getUniqueId()).orElse(null);
            if (snapshot == null) return;
            // Une seule fois, même si le serveur s'arrête au milieu.
            module.store().pending(snapshot.id(), "");
            Set<String> chosen = Set.of(snapshot.pending().split(","));
            for (Part part : Part.values()) {
                String saved = snapshot.parts().get(part.name());
                if (saved == null || !chosen.contains(part.name()) || !keepers.containsKey(part)) continue;
                try {
                    keepers.get(part).restore(player, saved);
                } catch (RuntimeException | SQLException e) {
                    // Les autres parties doivent être rendues quand même.
                    module.plugin().getLogger().log(java.util.logging.Level.SEVERE, part + " non rendu à " + player.getName()
                            + " (photo " + snapshot.id() + " dans mort.db)", e);
                }
            }
            player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 600, 0));
            player.saveData();
            player.sendMessage(module.messages().get("rez-rendu"));
        });
    }
}
