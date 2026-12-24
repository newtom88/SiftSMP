package fr.runehollow.smp.spirit;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.*;

public class SpiritTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test public void spendAndSurvive() throws Exception {
        Spirit spirit = new Spirit();
        assertFalse(spirit.learn(Spell.SOIN));
        spirit.gain(5000);
        assertEquals(Spirit.MAX, spirit.souls());
        assertTrue(spirit.learn(Spell.SOIN));
        assertTrue(spirit.learn(Spell.BOND));
        assertFalse(spirit.learn(Spell.BOND));
        assertEquals(700, spirit.souls());
        spirit.equip(Spell.SOIN, 1);
        assertEquals(Spell.BOND, spirit.slot(0));
        assertEquals(Spell.SOIN, spirit.slot(1));
        assertTrue(spirit.raise(Passive.MOISSON));
        assertEquals(500, spirit.souls());
        spirit.gain(100);
        assertEquals(610, spirit.souls());

        Path file = folder.getRoot().toPath().resolve("esprits.db");
        UUID id = UUID.randomUUID();
        try (SpiritStore store = new SpiritStore(file)) {
            store.save(Map.of(id, spirit));
        }
        try (SpiritStore store = new SpiritStore(file)) {
            Spirit read = store.all().get(id);
            assertEquals(610, read.souls());
            assertEquals(1, read.level(Passive.MOISSON));
            assertEquals(Spell.BOND, read.slot(0));
            assertTrue(read.knows(Spell.SOIN));
        }
    }

    @Test public void oneChancePerLife() {
        Spirit spirit = new Spirit();
        assertFalse(spirit.useChance());
        spirit.gain(1000);
        assertTrue(spirit.prepareChance(1000));
        assertTrue(spirit.useChance());
        assertFalse(spirit.useChance());
        spirit.gain(1000);
        assertFalse(spirit.prepareChance(1000));
        spirit.raise(Passive.VITALITE);
        spirit.raise(Passive.PLUME);
        spirit.raise(Passive.PLUME);
        String before = spirit.passivesText();
        spirit.die(1);
        assertEquals(0, spirit.souls());
        assertEquals("chaque passif perd un niveau", 0, spirit.level(Passive.VITALITE));
        assertEquals(1, spirit.level(Passive.PLUME));
        spirit.restore(120, before);
        assertEquals("rendus par le staff", 2, spirit.level(Passive.PLUME));
        assertEquals(120, spirit.souls());
        spirit.gain(1000);
        assertTrue(spirit.prepareChance(1000));
    }

    @Test public void memoryKeepsAPartAndEconomyCutsTheCost() {
        Spirit spirit = Spirit.read(1000, "AUCUNE", "MEMOIRE:2,ECONOMIE:3", "", "");
        assertEquals("80 âmes, moins 18 %", 66, spirit.cost(Spell.SOIN, false));
        assertEquals(33, spirit.cost(Spell.SOIN, true));
        assertEquals("l'Éveil ne se réduit pas lui-même", spirit.cost(Spell.EVEIL, false), spirit.cost(Spell.EVEIL, true));
        spirit.die(1);
        assertEquals(200, spirit.souls());
        assertEquals(1, spirit.level(Passive.MEMOIRE));
    }

    @Test public void everythingIsAffordable() {
        for (int level = 0; level < Passive.MAX; level++) assertTrue(Passive.price(level) <= Spirit.MAX);
        for (Passive passive : Passive.values()) assertFalse(passive.describe(1).isEmpty());
    }

    @Test public void spellsHaveThreeLevels() {
        // Sauvegarde d'avant les niveaux : un sort sans nombre est au niveau 1.
        Spirit spirit = Spirit.read(1000, "AUCUNE", "", "SOIN,BOND:3,INCONNU:2", "SOIN,");
        assertEquals(1, spirit.level(Spell.SOIN));
        assertEquals(3, spirit.level(Spell.BOND));
        assertFalse(spirit.improve(Spell.BOND));
        assertFalse("pas appris", spirit.improve(Spell.GIVRE));
        assertTrue(spirit.improve(Spell.SOIN));
        assertEquals(700, spirit.souls());
        assertEquals("SOIN:2,BOND:3", spirit.spellsText());
        for (Spell spell : Spell.values()) for (int level = 0; level < Spell.MAX; level++) assertTrue(spell.price(level) <= Spirit.MAX);
        assertEquals(0, Spell.SOIN.shards(1));
        assertEquals(Spell.SHARDS, Spell.SOIN.shards(2));
    }

    @Test public void eachRaceHasItsOwnSpell() {
        for (fr.runehollow.smp.race.Race race : fr.runehollow.smp.race.Race.values()) {
            assertEquals(race.name(), 8, java.util.Arrays.stream(Spell.values()).filter(s -> s.usable(race)).count());
            assertFalse(race.name(), race.power().isEmpty());
        }
    }
}
