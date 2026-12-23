package fr.runehollow.smp.race;

/** Expérience de race et points de compétence, sans dépendance au serveur. */
public final class RaceTree {

    public static final int DEPTH = 3;
    /** Trois branches de trois niveaux. */
    public static final int MAX_POINTS = 9;

    public enum Branch { POUVOIR, CORPS, VOLONTE }

    /** Compétences d'un joueur pour sa race actuelle. */
    public record Skills(long xp, int power, int body, int will) {

        public static final Skills NONE = new Skills(0, 0, 0, 0);

        public int level(Branch branch) {
            return switch (branch) {
                case POUVOIR -> power;
                case CORPS -> body;
                case VOLONTE -> will;
            };
        }

        public int free() {
            return points(xp) - power - body - will;
        }

        public boolean canLearn(Branch branch) {
            return free() > 0 && level(branch) < DEPTH;
        }

        public Skills learn(Branch branch) {
            return new Skills(xp, power + (branch == Branch.POUVOIR ? 1 : 0), body + (branch == Branch.CORPS ? 1 : 0),
                    will + (branch == Branch.VOLONTE ? 1 : 0));
        }

        public Skills gain(long amount) {
            return new Skills(Math.min(xp + Math.max(0, amount), need(MAX_POINTS)), power, body, will);
        }

        public Skills reset() {
            return new Skills(xp, 0, 0, 0);
        }
    }

    private RaceTree() {
    }

    /** XP totale pour obtenir le n-ième point : 200, 600, 1200, 2000... */
    public static long need(int points) {
        return 100L * points * (points + 1);
    }

    public static int points(long xp) {
        int points = 0;
        while (points < MAX_POINTS && xp >= need(points + 1)) points++;
        return points;
    }
}
