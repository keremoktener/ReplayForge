package dev.replayforge;

import static dev.replayforge.Model.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class BrokerTest {
  private Broker broker(Fault f, Handler handler) {
    var a = new Consumer("a", "workers", List.of("e"), 5);
    var b = new Consumer("b", "audit", List.of("e"), 1);
    var policy =
        new Policy(1, 2, 10, 0, 42, List.of(a, b), List.of(new Rule(f, "a", "e", 1, 1, 30)));
    var broker = new Broker(policy, handler, Map.of());
    for (int i = 1; i <= 3; i++) broker.publish("source", new Output("e", i, 100), 0);
    return broker;
  }

  @Test
  void resetReproducesFreshRun() {
    var b = broker(Fault.CRASH_BEFORE, (c, m, s, v) -> Result.ack());
    var trace = new ArrayList<Operation>();
    while (!b.done()) trace.add(b.step());
    b.reset();
    assertTrue(b.done());
    for (int i = 1; i <= 3; i++) b.publish("source", new Output("e", i, 100), 0);
    assertNull(b.tick());
    b.resume();
    for (var expected : trace) assertEquals(expected, b.tick());
    assertTrue(b.done());
  }

  @Test
  void staticAssignmentSplitsPartitionsWithinOneGroup() {
    var a = new Consumer("a", "workers", List.of("e"), 1);
    var b = new Consumer("b", "workers", List.of("e"), 1);
    var policy = new Policy(2, 0, 0, 0, 0, List.of(a, b), List.of());
    var broker =
        new Broker(
            policy,
            (c, m, s, v) -> {
              s.merge(c, 1, Integer::sum);
              assertEquals(m.partition() == 0 ? "a" : "b", c);
              return Result.ack();
            },
            Map.of());
    for (int i = 1; i <= 6; i++) broker.publish("source", new Output("e", i, 1), 0);
    while (!broker.done()) broker.step();
    assertEquals(Map.of("a", 3, "b", 3), broker.state());
  }

  @Test
  void crashDiscardsMemoryAndKeepsCommit() {
    var b =
        broker(
            Fault.CRASH_AFTER,
            (c, m, s, v) -> {
              if (c.equals("a") && m.order() == 1) {
                assertTrue(v.isEmpty());
                v.put("x", 1);
                s.merge("count", 1, Integer::sum);
              }
              return Result.ack();
            });
    while (!b.done()) b.step();
    assertEquals(2, b.state().get("count"));
  }

  @Test
  void groupsAndPartitionOrder() {
    for (var fault : Fault.values()) {
      var b = broker(fault, (c, m, s, v) -> Result.ack());
      var trace = new ArrayList<Operation>();
      while (!b.done()) trace.add(b.step());
      var offsets =
          trace.stream()
              .filter(o -> o.consumer().equals("a") && o.type().equals("PROCESS"))
              .map(o -> o.message().offset())
              .toList();
      assertEquals(
          fault == Fault.DUPLICATE || fault == Fault.CRASH_AFTER
              ? List.of(0L, 0L, 1L, 2L)
              : List.of(0L, 1L, 2L),
          offsets);
      assertEquals(
          "b",
          trace.stream().filter(o -> o.type().equals("ACK")).findFirst().orElseThrow().consumer());
      assertEquals(2L, trace.getLast().offsets().get("workers/e/0"));
    }
  }

  @Test
  void noAcknowledgementExhaustsAttempts() {
    var b = broker(Fault.FAIL, (c, m, s, v) -> new Result(List.of(), false));
    while (!b.done()) b.step();
    assertEquals(6, b.deadLetters().size());
  }
}
