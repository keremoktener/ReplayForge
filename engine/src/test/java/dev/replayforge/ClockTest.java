package dev.replayforge;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ClockTest {
    @Test void stableTiesPauseAndReset() {
        var clock = new Clockwork<String>();
        var seen = new ArrayList<String>();
        clock.schedule(8,"a");
        clock.schedule(2,"b");
        clock.schedule(8,"c");
        assertFalse(clock.tick(seen::add));
        clock.step(seen::add);
        assertEquals(2,clock.now());
        clock.start();
        clock.tick(seen::add);
        clock.pause();
        assertFalse(clock.tick(seen::add));
        clock.start();
        clock.tick(seen::add);
        assertEquals(List.of("b","a","c"),seen);
        clock.reset();
        assertEquals(0,clock.now());
        assertTrue(clock.empty());
        assertThrows(IllegalArgumentException.class,()->clock.schedule(-1,"x"));
    }
}
