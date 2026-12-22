package fr.runehollow.smp.teleport;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.boss.DragonBattle;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;

/** Cherche un lieu sûr au hasard, un chunk à la fois et en arrière-plan : le serveur ne se fige pas. */
public final class SpotFinder {

    private SpotFinder() {
    }

    /** Premier monde de ce type, ou null. */
    public static World world(World.Environment type) {
        return Bukkit.getWorlds().stream().filter(w -> w.getEnvironment() == type).findFirst().orElse(null);
    }

    /** Le dragon de ce monde a-t-il été vaincu au moins une fois ? */
    public static boolean dragonKilled(World end) {
        DragonBattle battle = end == null ? null : end.getEnderDragonBattle();
        return battle != null && battle.hasBeenPreviouslyKilled();
    }

    /** "done" reçoit null si rien n'a été trouvé. "picker" choisit un lieu dans un chunk, ou null. */
    public static void search(World world, int min, int max, int tries,
                              Function<Chunk, Location> picker, Consumer<Location> done) {
        if (tries == 0) {
            done.accept(null);
            return;
        }
        // Overworld : autour du spawn. Ailleurs : autour de 0, 0.
        Location center = world.getEnvironment() == World.Environment.NORMAL ? world.getSpawnLocation()
                : new Location(world, 0, 0, 0);
        int[] point = Travel.randomPoint(ThreadLocalRandom.current(), center.getBlockX(), center.getBlockZ(), min, max);
        if (!world.getWorldBorder().isInside(new Location(world, point[0], 64, point[1]))) {
            search(world, min, max, tries - 1, picker, done);
            return;
        }
        world.getChunkAtAsync(point[0] >> 4, point[1] >> 4).whenComplete((chunk, error) -> {
            if (error != null) {
                Bukkit.getLogger().log(Level.WARNING, "[SmpCore] Chunk non généré", error);
                done.accept(null);
                return;
            }
            Location spot = picker.apply(chunk);
            if (spot != null) done.accept(spot);
            else search(world, min, max, tries - 1, picker, done);
        });
    }
}
