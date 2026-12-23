package fr.runehollow.smp.staff;

import java.util.UUID;

/** until : fin en millisecondes, 0 si définitif ou sans durée. lifted : qui l'a levée, vide sinon. */
public record Sanction(long id, UUID player, String name, Type type, String reason, String author, long at, long until, String lifted) {

    public enum Type {
        WARN("Avertissement"), MUTE("Muet"), KICK("Expulsion"), BAN("Bannissement");

        private final String label;

        Type(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** Un avertissement ou une expulsion n'a pas d'effet dans le temps. */
    public boolean active(long now) {
        return (type == Type.MUTE || type == Type.BAN) && lifted.isEmpty() && (until == 0 || until > now);
    }
}
