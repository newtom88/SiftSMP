package fr.runehollow.smp.clan;

/** Du moins au plus gradé : l'ordre compte. */
public enum Role {
    MEMBRE("Membre"), OFFICIER("Officier"), CHEF("Chef");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean atLeast(Role other) {
        return compareTo(other) >= 0;
    }
}
