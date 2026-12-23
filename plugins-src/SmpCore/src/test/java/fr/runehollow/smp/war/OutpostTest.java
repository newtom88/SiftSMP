package fr.runehollow.smp.war;

import org.junit.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.*;

public class OutpostTest {
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    @Test public void aClanMustStayAlone() {
        Outpost post = new Outpost(null, 0);
        for (int i = 0; i < 9; i++) assertEquals(Outpost.Event.PROGRESS, post.tick(a, 10, 0, 1000));
        assertNull(post.owner());
        assertEquals("disputé", Outpost.Event.NONE, post.tick(null, 10, 0, 1000));
        assertEquals("un autre repart de zéro", Outpost.Event.PROGRESS, post.tick(b, 10, 0, 1000));
        assertEquals(1, post.held());
        for (int i = 0; i < 8; i++) post.tick(b, 10, 0, 1000);
        assertEquals(Outpost.Event.CAPTURED, post.tick(b, 10, 0, 1000));
        assertEquals(b, post.owner());
    }

    @Test public void theTruceProtectsTheWinner() {
        Outpost post = new Outpost(b, 1000);
        for (int i = 0; i < 50; i++) assertEquals(Outpost.Event.NONE, post.tick(a, 10, 500, 1000));
        for (int i = 0; i < 9; i++) post.tick(a, 10, 1500, 1000);
        assertEquals("le propriétaire revient seul", Outpost.Event.NONE, post.tick(b, 10, 1500, 1000));
        assertEquals(0, post.held());
        for (int i = 0; i < 10; i++) post.tick(a, 10, 1500, 1000);
        assertEquals(a, post.owner());
        assertEquals(2500, post.safeUntil());
    }

    @Test public void twoClansHoldNothing() {
        assertNull(Presence.alone(Set.of()));
        assertNull(Presence.alone(Set.of(a, b)));
        assertEquals(a, Presence.alone(Set.of(a)));
    }
}
