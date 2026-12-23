package fr.runehollow.smp.trade;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ce qu'un joueur met dans un échange. Les objets restent dans son inventaire jusqu'à la fin : on retient
 * seulement la case et une copie, puis on vérifie que rien n'a bougé. T : le type d'objet, pour les tests.
 */
final class Offer<T> {

    static final int MAX = 12;

    private final Map<Integer, T> items = new LinkedHashMap<>();
    private long money;
    private boolean ready;

    Map<Integer, T> items() {
        return items;
    }

    long money() {
        return money;
    }

    boolean ready() {
        return ready;
    }

    void ready(boolean value) {
        ready = value;
    }

    /** false si l'offre est pleine ou si cette case y est déjà. */
    boolean add(int slot, T item) {
        return items.size() < MAX && items.putIfAbsent(slot, item) == null;
    }

    void remove(int slot) {
        items.remove(slot);
    }

    void money(long amount, long balance) {
        money = Math.clamp(amount, 0, Math.max(0, balance));
    }
}
