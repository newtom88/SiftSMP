package fr.runehollow.smp.race;

/** Expérience de race et points de compétence, sans dépendance au serveur. */
public final class RaceTree {

    public static final int DEPTH = 3;
    /** Prix d'une maîtrise, et points à dépenser avant dans les branches. */
    public static final int MASTERY_COST = 3;
    public static final int MASTERY_NEEDS = 6;
    /** Trois branches de trois niveaux, et une maîtrise. */
    public static final int MAX_POINTS = 9 + MASTERY_COST;

    public enum Branch { POUVOIR, CORPS, VOLONTE }

    /** Compétences d'un joueur pour sa race actuelle. */
    public record Skills(long xp, int power, int body, int will, int mastery) {

        public static final Skills NONE = new Skills(0, 0, 0, 0, 0);

        public int level(Branch branch) {
            return switch (branch) {
                case POUVOIR -> power;
                case CORPS -> body;
                case VOLONTE -> will;
            };
        }

        public int free() {
            return points(xp) - branches() - (mastery > 0 ? MASTERY_COST : 0);
        }

        /** Points dépensés dans les trois branches. */
        public int branches() {
            return power + body + will;
        }

        public boolean canMaster() {
            return mastery == 0 && branches() >= MASTERY_NEEDS && free() >= MASTERY_COST;
        }

        public Skills master(int choice) {
            return new Skills(xp, power, body, will, choice);
        }

        public boolean canLearn(Branch branch) {
            return free() > 0 && level(branch) < DEPTH;
        }

        public Skills learn(Branch branch) {
            return new Skills(xp, power + (branch == Branch.POUVOIR ? 1 : 0), body + (branch == Branch.CORPS ? 1 : 0),
                    will + (branch == Branch.VOLONTE ? 1 : 0), mastery);
        }

        public Skills gain(long amount) {
            return new Skills(Math.min(xp + Math.max(0, amount), need(MAX_POINTS)), power, body, will, mastery);
        }

        public Skills reset() {
            return new Skills(xp, 0, 0, 0, 0);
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
