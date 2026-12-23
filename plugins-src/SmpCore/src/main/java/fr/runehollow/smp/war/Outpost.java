package fr.runehollow.smp.war;

import java.util.UUID;

/** État d'un avant-poste, sans dépendance au serveur. Un clan seul le prend après "seconds" secondes de présence. */
final class Outpost {

    enum Event { NONE, PROGRESS, CAPTURED }

    private UUID owner;
    private UUID attacker;
    private int held;
    private long safeUntil;

    Outpost(UUID owner, long safeUntil) {
        this.owner = owner;
        this.safeUntil = safeUntil;
    }

    /** Appelé chaque seconde. alone : le clan présent, null si la zone est vide ou disputée. */
    Event tick(UUID alone, int seconds, long now, long truce) {
        if (alone == null || alone.equals(owner) || now < safeUntil) {
            // Zone vide ou disputée : l'avance de l'attaquant fond peu à peu. Le propriétaire seul l'efface.
            if (alone != null) held = 0;
            else held = Math.max(0, held - 1);
            return Event.NONE;
        }
        if (!alone.equals(attacker)) {
            attacker = alone;
            held = 0;
        }
        if (++held < seconds) return Event.PROGRESS;
        owner = alone;
        attacker = null;
        held = 0;
        safeUntil = now + truce;
        return Event.CAPTURED;
    }

    void release() {
        owner = null;
        safeUntil = 0;
    }

    UUID owner() {
        return owner;
    }

    int held() {
        return held;
    }

    long safeUntil() {
        return safeUntil;
    }
}
