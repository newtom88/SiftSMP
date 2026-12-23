package fr.runehollow.smp.guard;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.Map;

/** Mesures d'un joueur, sans dépendance au serveur : les seuils se testent sans jouer. */
final class Watch {

    enum Check {
        VITESSE("vitesse"), VOL("vol"), CADENCE("clics trop rapides"), TEMPS("jeu accéléré"), VISEE("frappe hors de vue");

        final String label;

        Check(String label) {
            this.label = label;
        }
    }

    private static final int WINDOW = 1000;

    private final Map<Check, Double> points = new EnumMap<>(Check.class);
    private final ArrayDeque<Long> attacks = new ArrayDeque<>();
    /** Pas horizontaux de la dernière seconde : heure et distance. */
    private final ArrayDeque<double[]> steps = new ArrayDeque<>();
    private double travelled;
    private long exemptUntil;
    private long airSince;
    private int ticks;
    private long ticksFrom;

    /** Téléportation, choc, élan... : ce qui suit n'est pas de la triche. */
    void exempt(long until) {
        exemptUntil = Math.max(exemptUntil, until);
        steps.clear();
        travelled = 0;
        airSince = 0;
        ticksFrom = 0;
    }

    boolean exempted(long now) {
        return now < exemptUntil;
    }

    /** Distance horizontale parcourue pendant la dernière seconde. */
    double move(double distance, long now) {
        steps.addLast(new double[]{now, distance});
        travelled += distance;
        while (!steps.isEmpty() && now - steps.getFirst()[0] > WINDOW) travelled -= steps.removeFirst()[1];
        return travelled;
    }

    /** Millisecondes passées en l'air sans descendre. */
    long air(boolean supported, double dy, long now) {
        if (supported || dy < -0.08) {
            airSince = 0;
            return 0;
        }
        if (airSince == 0) airSince = now;
        return now - airSince;
    }

    /** Coups portés pendant les deux dernières secondes. */
    int attack(long now) {
        attacks.addLast(now);
        while (now - attacks.getFirst() > 2000) attacks.removeFirst();
        return attacks.size();
    }

    /** Rythme du jeu en ticks par seconde, mesuré toutes les 10 s. 0 : pas encore de mesure. */
    double tick(long now) {
        if (ticksFrom == 0) {
            ticksFrom = now;
            ticks = 0;
            return 0;
        }
        ticks++;
        if (now - ticksFrom < 10_000) return 0;
        double rate = ticks * 1000.0 / (now - ticksFrom);
        ticksFrom = now;
        ticks = 0;
        return rate;
    }

    /** Ajoute des points et retourne le total de cette mesure. */
    double suspect(Check check, double amount) {
        return points.merge(check, amount, Double::sum);
    }

    /** Appelé chaque seconde : une erreur isolée s'oublie. */
    void cool() {
        points.replaceAll((check, total) -> Math.max(0, total - 0.05));
        points.values().removeIf(total -> total == 0);
    }

    Map<Check, Double> points() {
        return Map.copyOf(points);
    }

    double total() {
        return points.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    void forgive(Check check) {
        points.remove(check);
    }
}
