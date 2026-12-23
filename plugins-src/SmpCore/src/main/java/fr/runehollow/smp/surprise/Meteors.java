package fr.runehollow.smp.surprise;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.util.Squad;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/** Pluie de météorites : des blocs de roche brûlante et de minerais tombent autour d'un point annoncé. */
final class Meteors implements Surprise {

    private static final int WARNING = 120;
    private static final int ROCKS = 7;

    private final HardcoreModule hardcore;
    private Location spot;

    Meteors(HardcoreModule hardcore) {
        this.hardcore = hardcore;
    }

    @Override
    public String label() {
        return "Pluie de météorites";
    }

    @Override
    public void begin(Consumer<Boolean> ready) {
        World world = SpotFinder.world(World.Environment.NORMAL);
        if (world == null) {
            ready.accept(false);
            return;
        }
        SpotFinder.search(world, 300, 1800, 40, SafeSpot::find, at -> {
            spot = at;
            if (at != null) {
                hardcore.plugin().getServer().broadcast(hardcore.messages().get("meteores-annonce", "x", at.getBlockX(), "z", at.getBlockZ(), "minutes", WARNING / 60));
            }
            ready.accept(at != null);
        });
    }

    @Override
    public boolean tick(int second) {
        if (second < WARNING) return true;
        int since = second - WARNING;
        if (since % 4 == 0) fall();
        if (since < 4 * (ROCKS - 1)) return true;
        hardcore.plugin().getServer().broadcast(hardcore.messages().get("meteores-fin", "x", spot.getBlockX(), "z", spot.getBlockZ()));
        return false;
    }

    private void fall() {
        World world = spot.getWorld();
        Location target = Squad.around(spot, 0, 22);
        world.getChunkAtAsync(target).thenAccept(chunk -> {
            // Jamais chez quelqu'un, au spawn ou sur un avant-poste.
            if (SpotFinder.avoided(chunk)) return;
            for (int up = 0; up < 40; up += 2) {
                world.spawnParticle(Particle.FLAME, target.clone().add(up * 0.4, up, 0), 4, 0.3, 0.3, 0.3, 0.02, null, true);
            }
            world.spawnParticle(Particle.EXPLOSION_EMITTER, target, 1);
            world.playSound(target, Sound.ENTITY_GENERIC_EXPLODE, 6, 0.6f);
            pile(target.getBlock());
            // Une secousse pour les imprudents : 3 coeurs au centre, sans pouvoir achever.
            for (var player : target.getNearbyPlayers(5)) player.damage(Math.min(6, Math.max(0, player.getHealth() - 2)));
        });
    }

    /** Posée sur le sol, dans l'air seulement : aucune construction n'est remplacée. */
    private static void pile(Block center) {
        for (int x = -2; x <= 2; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int z = -2; z <= 2; z++) {
                    if (x * x + y * y + z * z > 5) continue;
                    Block block = center.getRelative(x, y, z);
                    if (!block.isReplaceable() || SpotFinder.avoided(block.getChunk())) continue;
                    // En l'air au-dessus d'un creux, le bloc flotterait.
                    if (y == 0 && !block.getRelative(0, -1, 0).isSolid()) continue;
                    if (y > 0 && block.getRelative(0, -1, 0).isEmpty()) continue;
                    block.setType(rock());
                }
            }
        }
    }

    static Material rock() {
        int roll = ThreadLocalRandom.current().nextInt(100);
        if (roll < 2) return Material.ANCIENT_DEBRIS;
        if (roll < 7) return Material.DIAMOND_ORE;
        if (roll < 13) return Material.RAW_GOLD_BLOCK;
        if (roll < 22) return Material.RAW_IRON_BLOCK;
        return roll < 40 ? Material.MAGMA_BLOCK : Material.BLACKSTONE;
    }

    @Override
    public String place() {
        return spot == null ? "?" : spot.getBlockX() + ", " + spot.getBlockZ();
    }

    @Override
    public void end() {
        spot = null;
    }
}
