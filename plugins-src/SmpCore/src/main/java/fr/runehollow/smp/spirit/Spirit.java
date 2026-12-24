package fr.runehollow.smp.spirit;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Réserve d'âmes et achats d'un joueur, sans dépendance au serveur. */
public final class Spirit {

    public static final int MAX = 1000;

    /** Seconde chance : une seule par vie. */
    public enum Chance { AUCUNE, PRETE, UTILISEE }

    private int souls;
    private Chance chance = Chance.AUCUNE;
    private final Map<Passive, Integer> passives = new EnumMap<>(Passive.class);
    private final Map<Spell, Integer> spells = new EnumMap<>(Spell.class);
    private final Spell[] slots = new Spell[2];

    public static Spirit read(int souls, String chance, String passives, String spells, String slots) {
        Spirit spirit = new Spirit();
        spirit.souls = Math.clamp(souls, 0, MAX);
        spirit.chance = parse(Chance.class, chance) == null ? Chance.AUCUNE : parse(Chance.class, chance);
        for (String part : passives.split(",")) {
            String[] pair = part.split(":");
            Passive passive = pair.length == 2 ? parse(Passive.class, pair[0]) : null;
            if (passive != null) spirit.passives.put(passive, Math.clamp(Integer.parseInt(pair[1]), 0, Passive.MAX));
        }
        for (String part : spells.split(",")) {
            // "SOIN:2", ou "SOIN" dans les sauvegardes d'avant les niveaux.
            String[] pair = part.split(":");
            Spell spell = parse(Spell.class, pair[0]);
            if (spell != null) spirit.spells.put(spell, pair.length == 2 ? Math.clamp(Integer.parseInt(pair[1]), 1, Spell.MAX) : 1);
        }
        String[] equipped = slots.split(",", -1);
        for (int i = 0; i < Math.min(2, equipped.length); i++) spirit.slots[i] = parse(Spell.class, equipped[i]);
        return spirit;
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name) {
        return Arrays.stream(type.getEnumConstants()).filter(e -> e.name().equals(name)).findFirst().orElse(null);
    }

    public String passivesText() {
        return passives.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.joining(","));
    }

    public String spellsText() {
        return spells.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.joining(","));
    }

    public String slotsText() {
        return (slots[0] == null ? "" : slots[0]) + "," + (slots[1] == null ? "" : slots[1]);
    }

    public int souls() {
        return souls;
    }

    public Chance chance() {
        return chance;
    }

    public int level(Passive passive) {
        return passives.getOrDefault(passive, 0);
    }

    public boolean knows(Spell spell) {
        return spells.containsKey(spell);
    }

    /** null si l'emplacement est vide. */
    public Spell slot(int index) {
        return slots[index];
    }

    public void gain(int amount) {
        souls = Math.min(MAX, souls + Math.max(0, amount) * (100 + Passive.MOISSON.value(level(Passive.MOISSON))) / 100);
    }

    /** Résurrection par le staff : la réserve telle qu'elle était, sans le bonus de Moisson. */
    public void restore(int amount, String saved) {
        souls = Math.clamp(amount, 0, MAX);
        // Les passifs perdus à cette mort reviennent ; ceux gagnés depuis restent.
        for (Map.Entry<Passive, Integer> each : read(0, "", saved, "", "").passives.entrySet()) passives.merge(each.getKey(), each.getValue(), Math::max);
    }

    public boolean spend(int amount) {
        if (souls < amount) return false;
        souls -= amount;
        return true;
    }

    public boolean raise(Passive passive) {
        int level = level(passive);
        if (level >= Passive.MAX || !spend(Passive.price(level))) return false;
        passives.put(passive, level + 1);
        return true;
    }

    public boolean learn(Spell spell) {
        if (knows(spell) || !spend(spell.price(0))) return false;
        spells.put(spell, 1);
        // Équipé tout de suite s'il reste une place.
        if (slots[0] == null) slots[0] = spell;
        else if (slots[1] == null) slots[1] = spell;
        return true;
    }

    /** 0 si le sort n'est pas appris. */
    public int level(Spell spell) {
        return spells.getOrDefault(spell, 0);
    }

    /** Les Éclats du Vide sont pris par l'appelant. */
    public boolean improve(Spell spell) {
        int level = level(spell);
        if (level == 0 || level >= Spell.MAX || !spend(spell.price(level))) return false;
        spells.put(spell, level + 1);
        return true;
    }

    /** Secondes entre deux lancers pour ce joueur. */
    public double cooldown(Spell spell) {
        return spell.cooldown() * (100 - Passive.CANALISATION.value(level(Passive.CANALISATION))) / 100.0;
    }

    /** Âmes par lancer pour ce joueur. Pendant l'Éveil, les autres sorts coûtent moitié moins. */
    public int cost(Spell spell, boolean awake) {
        int cost = (spell.cost() * (100 - Passive.ECONOMIE.value(level(Passive.ECONOMIE))) + 99) / 100;
        return awake && spell != Spell.EVEIL ? (cost + 1) / 2 : cost;
    }

    /** Un sort n'occupe qu'un emplacement : l'équiper ailleurs l'échange. */
    public void equip(Spell spell, int index) {
        if (!knows(spell)) return;
        if (slots[1 - index] == spell) slots[1 - index] = slots[index];
        slots[index] = spell;
    }

    public boolean prepareChance(int price) {
        if (chance != Chance.AUCUNE || !spend(price)) return false;
        chance = Chance.PRETE;
        return true;
    }

    /** true si la mort est évitée. */
    public boolean useChance() {
        if (chance != Chance.PRETE) return false;
        chance = Chance.UTILISEE;
        return true;
    }

    /** Vraie mort : la réserve est perdue, sauf la part de Mémoire, et une nouvelle vie donne droit à une nouvelle seconde chance. */
    public void die(int lost) {
        int kept = souls * Passive.MEMOIRE.value(level(Passive.MEMOIRE)) / 100;
        passives.replaceAll((passive, level) -> Math.max(0, level - Math.max(0, lost)));
        passives.values().removeIf(level -> level == 0);
        souls = kept;
        chance = Chance.AUCUNE;
    }
}
