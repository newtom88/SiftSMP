package fr.runehollow.smp.spirit;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Réserve d'âmes et achats d'un joueur, sans dépendance au serveur. */
public final class Spirit {

    public static final int MAX = 1000;

    /** Seconde chance : une seule par vie. */
    public enum Chance { AUCUNE, PRETE, UTILISEE }

    private int souls;
    private Chance chance = Chance.AUCUNE;
    private final Map<Passive, Integer> passives = new EnumMap<>(Passive.class);
    private final Set<Spell> spells = EnumSet.noneOf(Spell.class);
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
            Spell spell = parse(Spell.class, part);
            if (spell != null) spirit.spells.add(spell);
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
        return spells.stream().map(Enum::name).collect(Collectors.joining(","));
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
        return spells.contains(spell);
    }

    /** null si l'emplacement est vide. */
    public Spell slot(int index) {
        return slots[index];
    }

    public void gain(int amount) {
        souls = Math.min(MAX, souls + Math.max(0, amount) * (100 + Passive.MOISSON.value(level(Passive.MOISSON))) / 100);
    }

    /** Résurrection par le staff : la réserve telle qu'elle était, sans le bonus de Moisson. */
    public void restore(int amount) {
        souls = Math.clamp(amount, 0, MAX);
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
        if (knows(spell) || !spend(spell.price())) return false;
        spells.add(spell);
        // Équipé tout de suite s'il reste une place.
        if (slots[0] == null) slots[0] = spell;
        else if (slots[1] == null) slots[1] = spell;
        return true;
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

    /** Vraie mort : la réserve est perdue, et une nouvelle vie donne droit à une nouvelle seconde chance. */
    public void die() {
        souls = 0;
        chance = Chance.AUCUNE;
    }
}
