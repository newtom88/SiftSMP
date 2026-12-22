package fr.runehollow.smp.teleport;

import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** En hardcore, une téléportation ne doit jamais tuer. */
public final class SafeSpot {

    private static final Set<Material> DANGER = EnumSet.of(Material.LAVA, Material.FIRE, Material.SOUL_FIRE,
            Material.MAGMA_BLOCK, Material.CACTUS, Material.CAMPFIRE, Material.SOUL_CAMPFIRE,
            Material.SWEET_BERRY_BUSH, Material.POWDER_SNOW, Material.WITHER_ROSE, Material.POINTED_DRIPSTONE,
            Material.COBWEB, Material.NETHER_PORTAL, Material.END_PORTAL);
    private static final int NETHER_TOP = 118;
    private static final int NETHER_BOTTOM = 32;

    private SafeSpot() {
    }

    /** Cherche dans un chunk déjà chargé. null si rien ne convient. */
    public static Location find(Chunk chunk) {
        World world = chunk.getWorld();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 24; i++) {
            // De 2 à 13 : les blocs voisins vérifiés restent dans ce chunk, rien d'autre n'est chargé.
            int x = (chunk.getX() << 4) + random.nextInt(2, 14);
            int z = (chunk.getZ() << 4) + random.nextInt(2, 14);
            Block feet = world.getEnvironment() == World.Environment.NETHER ? netherFloor(world, x, z)
                    : world.getBlockAt(x, world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1, z);
            if (feet != null && landing(feet)) return feet.getLocation().add(0.5, 0, 0.5);
        }
        return null;
    }

    /** Grotte : sans lumière du ciel et sous la surface. null si ce chunk n'en a pas. */
    public static Location findCave(Chunk chunk) {
        World world = chunk.getWorld();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 48; i++) {
            int x = (chunk.getX() << 4) + random.nextInt(2, 14);
            int z = (chunk.getZ() << 4) + random.nextInt(2, 14);
            int top = Math.min(50, world.getHighestBlockYAt(x, z, HeightMap.OCEAN_FLOOR) - 8);
            for (int y = top; y > Math.max(world.getMinHeight() + 5, 0); y--) {
                Block feet = world.getBlockAt(x, y, z);
                if (feet.isEmpty() && feet.getLightFromSky() == 0 && landing(feet)) {
                    return feet.getLocation().add(0.5, 0, 0.5);
                }
            }
        }
        return null;
    }

    /** Sous le plafond de bedrock, le premier sol avec trois blocs d'air. */
    private static Block netherFloor(World world, int x, int z) {
        for (int y = NETHER_TOP; y > NETHER_BOTTOM; y--) {
            Block feet = world.getBlockAt(x, y, z);
            if (feet.isEmpty() && feet.getRelative(0, 1, 0).isEmpty() && feet.getRelative(0, 2, 0).isEmpty()
                    && feet.getRelative(0, -1, 0).isSolid()) return feet;
        }
        return null;
    }

    /** Sol solide, place pour le corps, ni lave ni feu à deux blocs. */
    public static boolean landing(Block feet) {
        Block ground = feet.getRelative(0, -1, 0);
        if (ground.getY() <= feet.getWorld().getMinHeight() || !ground.isSolid() || DANGER.contains(ground.getType())) {
            return false;
        }
        if (!free(feet) || !free(feet.getRelative(0, 1, 0))) return false;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -1; dy <= 2; dy++) {
                    Material near = feet.getRelative(dx, dy, dz).getType();
                    if (near == Material.LAVA || near == Material.FIRE || near == Material.SOUL_FIRE) return false;
                }
            }
        }
        return true;
    }

    private static boolean free(Block block) {
        return block.isPassable() && !block.isLiquid() && !DANGER.contains(block.getType());
    }

    /**
     * Contrôle plus souple pour un home ou un joueur : on accepte tapis, dalle, lit ou eau,
     * mais ni lave, ni feu, ni mur, ni vide. Le chunk doit être chargé.
     */
    public static boolean acceptable(Location at) {
        Block feet = at.getBlock();
        Block head = feet.getRelative(0, 1, 0);
        for (Block block : new Block[]{feet, head}) {
            if (DANGER.contains(block.getType()) || block.getType().isOccluding()) return false;
        }
        for (int down = 0; down <= 3; down++) {
            Block below = feet.getRelative(0, -down, 0);
            if (below.getType() == Material.LAVA || DANGER.contains(below.getType())) return false;
            if (below.isSolid() || below.getType() == Material.WATER) return true;
        }
        return false;
    }
}
