package fr.runehollow.smp.lag;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Retire les objets ordinaires qui traînent, seulement quand il y en a beaucoup, et après un avertissement. */
final class ClearLag {

    private final LagModule module;
    private long next;
    /** Heure du nettoyage annoncé, 0 si aucun. */
    private long due;

    ClearLag(LagModule module) {
        this.module = module;
    }

    void start() {
        next = System.currentTimeMillis() + interval();
        module.plugin().getServer().getScheduler().runTaskTimer(module.plugin(), this::tick, 100, 20);
    }

    private long interval() {
        return Math.max(1, module.plugin().getConfig().getLong("clearlag.intervalle")) * 60_000;
    }

    private void tick() {
        long now = System.currentTimeMillis();
        if (due > 0) {
            if (now >= due) clean();
            else if ((due - now) / 1000 == 9) announce(10);
            return;
        }
        if (now < next || !module.plugin().getConfig().getBoolean("clearlag.actif")) return;
        next = now + interval();
        if (litter().size() >= module.plugin().getConfig().getInt("clearlag.minimum")) schedule();
    }

    /** Une minute pour ramasser ses affaires. */
    void schedule() {
        if (due > 0) return;
        due = System.currentTimeMillis() + 60_000;
        announce(60);
    }

    private void announce(int seconds) {
        module.plugin().getServer().broadcast(module.messages().get("clearlag-annonce", "secondes", seconds));
    }

    int clean() {
        due = 0;
        next = System.currentTimeMillis() + interval();
        List<Entity> litter = litter();
        litter.forEach(Entity::remove);
        module.plugin().getServer().broadcast(module.messages().get("clearlag-fait", "nombre", litter.size()));
        return litter.size();
    }

    List<Entity> litter() {
        List<String> kept = module.plugin().getConfig().getStringList("clearlag.garder");
        List<Entity> found = new ArrayList<>();
        for (World world : module.plugin().getServer().getWorlds()) {
            for (Item item : world.getEntitiesByClass(Item.class)) if (ordinary(item, kept)) found.add(item);
            for (AbstractArrow arrow : world.getEntitiesByClass(AbstractArrow.class)) {
                if (arrow.isInBlock() && !(arrow instanceof Trident)) found.add(arrow);
            }
        }
        return found;
    }

    /** Un objet récent, précieux, enchanté ou renommé n'est jamais effacé. */
    private static boolean ordinary(Item item, List<String> kept) {
        ItemStack stack = item.getItemStack();
        if (item.getTicksLived() < 1200 || item.isUnlimitedLifetime() || stack.hasItemMeta()) return false;
        Material type = stack.getType();
        String name = type.name().toUpperCase(Locale.ROOT);
        return kept.stream().noneMatch(k -> name.contains(k.toUpperCase(Locale.ROOT)));
    }

    /** Résumé pour /clearlag info. */
    static int count(World world, Class<? extends Entity> type) {
        return (int) world.getEntitiesByClass(type).stream().filter(e -> !(e instanceof Player)).count();
    }
}
