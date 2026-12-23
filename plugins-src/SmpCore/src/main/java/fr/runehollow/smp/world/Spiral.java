package fr.runehollow.smp.world;

/** Numérote les chunks en spirale autour de 0, 0 : le centre de la carte est prêt en premier. */
final class Spiral {

    private Spiral() {
    }

    /** Position du n-ième chunk. 0 : le centre, 1 à 8 : l'anneau autour, 9 à 24 : le suivant... */
    static int[] at(long index) {
        if (index == 0) return new int[]{0, 0};
        int ring = (int) ((Math.sqrt(index) + 1) / 2);
        // Imprécision des racines sur les grands nombres.
        while (first(ring + 1) <= index) ring++;
        while (first(ring) > index) ring--;
        long rest = index - first(ring);
        int side = 2 * ring;
        int step = (int) (rest % side);
        return switch ((int) (rest / side)) {
            case 0 -> new int[]{ring, -ring + 1 + step};
            case 1 -> new int[]{ring - 1 - step, ring};
            case 2 -> new int[]{-ring, ring - 1 - step};
            default -> new int[]{-ring + 1 + step, -ring};
        };
    }

    private static long first(long ring) {
        return ring == 0 ? 0 : (2 * ring - 1) * (2 * ring - 1);
    }

    /** Nombre de chunks d'une carte carrée de "size" blocs de côté. */
    static long total(int size) {
        long radius = (size / 2 + 15) / 16;
        return (2 * radius + 1) * (2 * radius + 1);
    }
}
