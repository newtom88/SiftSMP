package fr.runehollow.smp.hardcore;

import java.util.UUID;

/** État hardcore d'un joueur. Immuable : chaque changement crée une nouvelle version. */
public record Soul(UUID id, String name, State state, int deaths, int revivals,
                   String cause, long diedAt, String place, String revivedBy) {

    public enum State {
        ALIVE,
        /** Mort : connexion refusée. */
        DEAD,
        /** Ressuscité, mais pas encore reconnecté. */
        RETURNING
    }

    public static Soul fresh(UUID id, String name) {
        return new Soul(id, name, State.ALIVE, 0, 0, "", 0, "", "");
    }

    Soul die(String name, String cause, long when, String place) {
        return new Soul(id, name, State.DEAD, deaths + 1, revivals, cause, when, place, "");
    }

    Soul revive(String by, boolean counted) {
        return new Soul(id, name, State.RETURNING, deaths, revivals + (counted ? 1 : 0),
                cause, diedAt, place, by);
    }

    Soul settle() {
        return new Soul(id, name, State.ALIVE, deaths, revivals, cause, diedAt, place, revivedBy);
    }
}
