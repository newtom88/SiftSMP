package fr.runehollow.smp.clan;

import java.util.ArrayList;
import java.util.List;

/** Ce que débloque chaque niveau de clan, sans dépendance au serveur. */
public final class ClanLevel {

    public static final int MAX = 11;
    public static final int HOME = 2;
    public static final int CHEST = 3;
    /** Bonus des membres sur leurs propres claims. */
    public static final int BLESSING = 11;

    private ClanLevel() {
    }

    /** Claims en plus de la limite normale. */
    public static int claims(int level) {
        return (level >= 4 ? 1 : 0) + (level >= 6 ? 1 : 0) + (level >= 8 ? 1 : 0) + (level >= 10 ? 2 : 0) + (level >= 11 ? 2 : 0);
    }

    public static int members(int level) {
        return (level >= 5 ? 2 : 0) + (level >= 9 ? 3 : 0);
    }

    /** Cases du coffre commun, 0 s'il n'est pas débloqué. */
    public static int chest(int level) {
        return level >= 7 ? 54 : level >= CHEST ? 27 : 0;
    }

    /** Nouveautés de ce niveau, pour le menu. */
    public static List<String> gains(int level) {
        List<String> gains = new ArrayList<>();
        if (level == HOME) gains.add("+ Home de clan : /clan home");
        int chest = chest(level);
        if (chest > chest(level - 1)) gains.add("+ Coffre commun de " + chest + " cases : /clan coffre");
        int claims = claims(level) - claims(level - 1);
        if (claims > 0) gains.add("+ " + claims + " claim" + (claims > 1 ? "s" : ""));
        int members = members(level) - members(level - 1);
        if (members > 0) gains.add("+ " + members + " places de membre");
        if (level == BLESSING) gains.add("+ Bénédiction : sur vos claims, minage +10 % et vitesse +5 %");
        return gains;
    }
}
