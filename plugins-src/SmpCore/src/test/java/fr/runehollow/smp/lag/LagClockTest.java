package fr.runehollow.smp.lag;

import org.junit.Test;

import static org.junit.Assert.*;

public class LagClockTest {
    private static long run(LagClock clock, long now, int ticks, long each) {
        for (int i = 0; i < ticks; i++) clock.tick(now += each, 1500);
        return now;
    }

    @Test public void aHealthyServerNeverSavesAnyone() {
        LagClock clock = new LagClock();
        assertFalse("au démarrage", clock.lagging(0, 10, 5000));
        long now = run(clock, 0, 200, 50);
        assertEquals(20, clock.tps(now), 0.01);
        assertFalse(clock.lagging(now, 10, 5000));
    }

    @Test public void aFreezeIsRememberedForAWhile() {
        LagClock clock = new LagClock();
        long now = run(clock, 0, 100, 50);
        clock.tick(now += 3000, 1500);
        assertTrue(clock.lagging(now, 10, 5000));
        now = run(clock, now, 200, 50);
        assertFalse(clock.lagging(now, 10, 5000));
    }

    @Test public void aSlowServerCounts() {
        LagClock clock = new LagClock();
        long now = run(clock, 0, 100, 200);
        assertEquals(5, clock.tps(now), 0.01);
        assertTrue(clock.lagging(now, 10, 5000));
    }
}
