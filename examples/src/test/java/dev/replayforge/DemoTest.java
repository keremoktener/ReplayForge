package dev.replayforge;

import static dev.replayforge.Model.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class DemoTest {
  @Test
  void seededJitterIsRepeatable() {
    var base = Scenario.demos().get(4);
    var p = base.policy();
    var config =
        new Scenario(
            "jitter",
            "test",
            5,
            20,
            5,
            true,
            false,
            new Policy(3, 2, 40, 25, 781, p.consumers(), p.rules()));
    assertEquals(run(config, false), run(config, true));
  }

  @Test
  void declinedPaymentNeverShipsOrRefunds() {
    var s =
        new Scenario("decline", "test", 1, 30, 4, true, true, Scenario.demos().getFirst().policy());
    var state = run(s, false).getLast().state();
    assertEquals(1, state.get("order.1.cancelled"));
    assertFalse(state.containsKey("order.1.shipped"));
    assertFalse(state.containsKey("order.1.refunded"));
  }

  private List<Operation> run(Scenario scenario, boolean pause) {
    var b = scenario.build();
    b.start();
    var trace = new ArrayList<Operation>();
    while (!b.done()) {
      trace.add(b.tick());
      if (pause) {
        b.pause();
        assertNull(b.tick());
        b.start();
      }
    }
    return trace;
  }

  @Test
  void allDemos() {
    var demos = Scenario.demos();
    for (int i = 0; i < 6; i++) {
      var trace = run(demos.get(i), false);
      assertEquals(trace, run(demos.get(i), true));
      var state = trace.getLast().state();
      assertEquals(i == 1, trace.stream().anyMatch(o -> !o.violations().isEmpty()));
      if (i < 3) {
        assertEquals(i == 1 ? 9800 : 4900, state.get("order.1.charged"));
        assertEquals(1, state.get("order.1.shipped"));
        assertEquals(
            i == 0 ? 1 : 2,
            trace.stream()
                .filter(o -> o.type().equals("DELIVER") && o.consumer().equals("Payment"))
                .count());
      }
      if (i == 3) {
        assertEquals(4900, state.get("order.1.refunded"));
        assertEquals(1, state.get("order.1.cancelled"));
        assertEquals(1, state.get("order.1.cancelNotice"));
      }
      if (i == 4)
        assertEquals(
            List.of(2, 1, 3),
            trace.stream()
                .filter(o -> o.type().equals("PROCESS") && o.consumer().equals("Payment"))
                .map(o -> o.message().order())
                .toList());
      if (i == 5) {
        assertEquals("DLQ", trace.getLast().type());
        assertEquals(3, trace.getLast().attempt());
      }
    }
  }

  @Test
  void invariantCoverage() {
    var m = new Message(1, "Order", "OrderCreated", 1, 10, "OrderCreated", 0, 0);
    assertEquals(
        5,
        Commerce.check(
                m,
                Map.of(
                    "stock",
                    -1,
                    "order.1.shipped",
                    1,
                    "order.1.cancelled",
                    1,
                    "order.1.refunded",
                    10,
                    "order.1.reserved",
                    2))
            .size());
  }
}
