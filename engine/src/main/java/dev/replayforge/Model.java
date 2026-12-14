package dev.replayforge;

import java.util.*;

public final class Model {
  private Model() {}

  public enum Fault {
    CRASH_BEFORE,
    CRASH_AFTER,
    UNAVAILABLE,
    FAIL,
    DELAY,
    DUPLICATE
  }

  public record Rule(
      Fault fault, String consumer, String event, int order, int attempt, int delay) {
    boolean matches(String name, Message m, int n) {
      return consumer.equals(name)
          && event.equals(m.event())
          && (order == 0 || order == m.order())
          && (attempt == 0 || attempt == n);
    }
  }

  public record Consumer(String name, String group, List<String> events, int processingMs) {
    public Consumer {
      events = List.copyOf(events);
    }
  }

  public record Policy(
      int partitions,
      int retries,
      int backoffMs,
      int jitterMs,
      long seed,
      List<Consumer> consumers,
      List<Rule> rules) {
    public Policy {
      consumers = List.copyOf(consumers);
      rules = List.copyOf(rules);
      if (partitions < 1
          || retries < 0
          || backoffMs < 0
          || jitterMs < 0
          || consumers.stream().anyMatch(c -> c.processingMs < 0))
        throw new IllegalArgumentException("Invalid broker timing or limits");
    }
  }

  public record Output(String event, int order, int amount) {}

  public record Message(
      long id,
      String producer,
      String event,
      int order,
      int amount,
      String topic,
      int partition,
      long offset) {}

  public record Result(List<Output> outputs, boolean acknowledge) {
    public Result {
      outputs = List.copyOf(outputs);
    }

    public static Result ack(Output... events) {
      return new Result(List.of(events), true);
    }
  }

  public record Violation(String entity, String expected, String observed) {}

  @FunctionalInterface
  public interface Invariant {
    List<Violation> check(Message message, Map<String, Integer> state);
  }

  @FunctionalInterface
  public interface Handler {
    Result process(
        String consumer,
        Message message,
        Map<String, Integer> state,
        Map<String, Integer> volatileState);
  }

  public record Operation(
      long sequence,
      long time,
      String type,
      Message message,
      String consumer,
      String group,
      int attempt,
      String failure,
      Map<String, Integer> state,
      List<Violation> violations,
      Map<String, Long> offsets,
      Map<String, Integer> depths,
      Map<String, Long> offlineUntil) {}
}
