package dev.replayforge;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class RunnerTest {
  @Test
  void restoreUsesVerifiedPrefixAndRejectsCorruption() {
    var history = mock(History.class);
    var runner = new Runner(history);
    var id = UUID.randomUUID();
    var scenario = Scenario.demos().get(1);
    var fresh = scenario.build();
    var first = fresh.step();
    var second = fresh.step();
    when(history.get(id))
        .thenReturn(new History.Summary(id, Instant.EPOCH, scenario, false, 1, 0, 0, 0, 0, 0));
    when(history.read(id, 0)).thenReturn(List.of(first));
    runner.command(id, "step", 1);
    verify(history).append(id, second, false);
    when(history.read(id, 0)).thenReturn(List.of(second));
    assertThrows(IllegalArgumentException.class, () -> runner.command(id, "resume", 5));
    assertFalse(runner.running(id));
  }
}
