package fr.runehollow.smp.surprise;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.util.Squad;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Pillager;
import org.bukkit.entity.Player;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Vindicator;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.ObjIntConsumer;

/** Trois vagues de pillards sur un village. Les défenseurs sont payés selon ce qu'ils ont abattu. */
final class Invasion implements Surprise, Listener {

    private static final int WARNING = 120;
    private static final int LIMIT = 20 * 60;
    private static final int WAVES = 3;

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final ObjIntConsumer<Player> souls;
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    private final Map<UUID, Integer> kills = new HashMap<>();
    private Location spot;
    private Squad squad;
    private int wave;
    private int size;
    private int pause;

    Invasion(HardcoreModule hardcore, EconomyModule economy, ObjIntConsumer<Player> souls) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.souls = souls;
    }

    @Override
    public String label() {
        return "Invasion";
    }

    /** Un village déjà chargé, donc proche d'un joueur, et hors des claims. Sinon, un camp dans la nature. */
    @Override
    public void begin(Consumer<Boolean> ready) {
        World world = SpotFinder.world(World.Environment.NORMAL);
        if (world == null) {
            ready.accept(false);
            return;
        }
        kills.clear();
        wave = 0;
        pause = 0;
        List<Villager> villagers = world.getEntitiesByClass(Villager.class).stream().filter(v -> !SpotFinder.avoided(v.getLocation().getChunk())).toList();
        if (!villagers.isEmpty()) {
            announce(villagers.get(ThreadLocalRandom.current().nextInt(villagers.size())).getLocation(), "invasion-village");
            ready.accept(true);
            return;
        }
        SpotFinder.search(world, 300, 1500, 40, SafeSpot::find, at -> {
            if (at != null) announce(at, "invasion-camp");
            ready.accept(at != null);
        });
    }

    private void announce(Location at, String message) {
        spot = at;
        at.getChunk().addPluginChunkTicket(hardcore.plugin());
        hardcore.plugin().getServer().broadcast(hardcore.messages().get(message, "x", at.getBlockX(), "z", at.getBlockZ(), "minutes", WARNING / 60));
    }

    @Override
    public boolean tick(int second) {
        if (second < WARNING) return true;
        if (second > LIMIT) {
            hardcore.plugin().getServer().broadcast(hardcore.messages().get("invasion-perdue"));
            return false;
        }
        int left = squad == null ? 0 : squad.tick();
        draw(left);
        if (left > 0) return true;
        if (squad != null) collect();
        if (wave == WAVES) {
            reward();
            return false;
        }
        // Dix secondes pour souffler entre deux vagues.
        if (++pause < 10 && wave > 0) return true;
        pause = 0;
        next();
        return true;
    }

    private List<Player> near() {
        return spot.getNearbyPlayers(64).stream().filter(p -> hardcore.registry().dead(p.getUniqueId()).isEmpty()).toList();
    }

    private void draw(int left) {
        bar.name(Component.text("Invasion, vague " + Math.max(1, wave) + " sur " + WAVES + " : " + left + " pillard(s)"));
        bar.progress(size == 0 ? 0 : Math.clamp((float) left / size, 0, 1));
        List<Player> near = near();
        for (Player player : hardcore.plugin().getServer().getOnlinePlayers()) {
            if (near.contains(player)) player.showBossBar(bar);
            else player.hideBossBar(bar);
        }
    }

    private void next() {
        wave++;
        squad = new Squad(new NamespacedKey(hardcore.plugin(), "invasion"), spot, 40);
        int count = Math.min(16, 3 + 2 * wave + 2 * near().size());
        for (int i = 0; i < count; i++) {
            if (i % 3 == 2) squad.add(Vindicator.class, null, 0, 1);
            else squad.add(Pillager.class, null, 0, 1);
        }
        if (wave == WAVES) squad.add(Ravager.class, "Ravageur de guerre", 0, 1);
        size = squad.size();
        spot.getWorld().playSound(spot, Sound.EVENT_RAID_HORN, 8, 1);
    }

    private void collect() {
        squad.kills().forEach((id, count) -> kills.merge(id, count, Integer::sum));
        squad = null;
    }

    private void reward() {
        hardcore.plugin().getServer().broadcast(hardcore.messages().get("invasion-gagnee", "nombre", kills.size()));
        kills.forEach((id, count) -> {
            Player player = Bukkit.getPlayer(id);
            if (player == null || hardcore.registry().dead(id).isPresent()) return;
            long money = 500 + 100L * Math.min(count, 25);
            economy.attempt(player, () -> economy.store().change(id, money, "evenement invasion"));
            souls.accept(player, Math.min(150, 10 * count));
            economy.deliver(player, new ItemStack(Material.EMERALD, Math.min(32, 2 * count)));
            player.sendMessage(hardcore.messages().get("invasion-butin", "nombre", count, "montant", economy.format(money)));
        });
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        if (squad != null) squad.died(event.getEntity(), event.getEntity().getKiller());
    }

    @Override
    public String place() {
        return spot == null ? "?" : spot.getBlockX() + ", " + spot.getBlockZ();
    }

    @Override
    public void end() {
        if (squad != null) squad.clear();
        squad = null;
        if (spot != null) spot.getChunk().removePluginChunkTicket(hardcore.plugin());
        spot = null;
        for (Player player : hardcore.plugin().getServer().getOnlinePlayers()) player.hideBossBar(bar);
    }
}
