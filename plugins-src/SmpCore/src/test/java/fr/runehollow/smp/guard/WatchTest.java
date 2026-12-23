package fr.runehollow.smp.guard;

import org.junit.Test;

import static org.junit.Assert.*;

public class WatchTest {
    @Test public void speedIsMeasuredOverOneSecond() {
        Watch watch = new Watch();
        double speed = 0;
        for (int i = 1; i <= 60; i++) speed = watch.move(0.35, i * 50L);
        assertEquals("7 blocs par seconde, un sprint", 7, speed, 0.6);
        watch.exempt(3500);
        assertTrue(watch.exempted(3400));
        assertFalse(watch.exempted(3600));
        assertEquals("une téléportation repart de zéro", 0.35, watch.move(0.35, 3600), 0.001);
    }

    @Test public void fallingIsNotFlying() {
        Watch watch = new Watch();
        for (long now = 0; now < 5000; now += 50) assertEquals(0, watch.air(false, -0.5, now));
        assertEquals(0, watch.air(false, 0, 5000));
        assertEquals(1600, watch.air(false, 0, 6600));
        assertEquals("un bloc sous les pieds", 0, watch.air(true, 0, 6650));
    }

    @Test public void aFastGameIsNoticed() {
        Watch watch = new Watch();
        double rate = 0;
        for (long now = 1; now < 10_100; now += 40) rate = Math.max(rate, watch.tick(now));
        assertEquals(25, rate, 0.5);
        Watch honest = new Watch();
        rate = 0;
        for (long now = 1; now < 20_200; now += 50) rate = Math.max(rate, honest.tick(now));
        assertEquals(20, rate, 0.2);
    }

    @Test public void mistakesAreForgotten() {
        Watch watch = new Watch();
        watch.suspect(Watch.Check.VOL, 1);
        assertEquals(3, watch.suspect(Watch.Check.VOL, 2), 0);
        for (int i = 0; i < 61; i++) watch.cool();
        assertEquals(0, watch.total(), 0.001);
        for (int i = 0; i < 30; i++) watch.attack(i * 50L);
        assertEquals(31, watch.attack(1500));
        assertEquals(1, watch.attack(9000));
    }
}
