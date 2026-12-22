package fr.runehollow.smp.claim;

import java.util.UUID;

/** Un chunk (16 x 16 blocs, de haut en bas) qui appartient à un clan. */
public record Claim(Spot spot, UUID clan, long at) {

    /** Coordonnées de chunk, pas de bloc. */
    public record Spot(String world, int x, int z) {
    }
}
