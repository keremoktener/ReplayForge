package dev.replayforge;

import static dev.replayforge.Model.*;

import java.util.*;

/** A broker owns all simulation state. Call from one thread at a time. */
public final class Broker {
  private final Policy policy;
  private final Handler handler;
  private final List<Invariant> checks;
  private final Clockwork<Runnable> clock = new Clockwork<>();
  private final Map<String, Long> next = new HashMap<>(),
      offsets = new HashMap<>(),
      offline = new HashMap<>(),
      generations = new HashMap<>();
  private final Map<String, Integer> depths = new HashMap<>();
  private final Map<String, Map<String, Integer>> memory = new HashMap<>();
  private final Map<String, Deque<Delivery>> lanes = new LinkedHashMap<>();
  private final List<Message> deadLetters = new ArrayList<>();
  private final Map<String, Integer> initialState;
  private Map<String, Integer> state;
  private final Random random;
  private long sequence, ids;
  private Operation last;

  public Broker(Policy policy, Handler handler, Map<String, Integer> initial, Invariant... checks) {
    this.policy = policy;
    this.handler = handler;
    this.checks = List.of(checks);
    state = initialState = Map.copyOf(initial);
    random = new Random(policy.seed());
  }

  public void start() {
    clock.start();
  }

  public void resume() {
    clock.start();
  }

  /** Return to the empty, pre-publication broker. Callers can then enqueue a new input batch. */
  public void reset() {
    clock.reset();
    next.clear();
    offsets.clear();
    offline.clear();
    generations.clear();
    depths.clear();
    memory.clear();
    lanes.clear();
    deadLetters.clear();
    random.setSeed(policy.seed());
    sequence = ids = 0;
    state = initialState;
    last = null;
  }

  public void pause() {
    clock.pause();
  }

  public boolean done() {
    return clock.empty();
  }

  public Operation step() {
    return clock.step(Runnable::run) ? last : null;
  }

  public Operation tick() {
    return clock.tick(Runnable::run) ? last : null;
  }

  public Map<String, Integer> state() {
    return state;
  }

  public List<Message> deadLetters() {
    return List.copyOf(deadLetters);
  }

  public void publish(String producer, Output output, long delay) {
    clock.schedule(
        delay,
        () -> {
          int p = Math.floorMod(output.order() - 1, policy.partitions());
          String topic = output.event();
          long offset = next.merge(topic + "/" + p, 1L, Long::sum) - 1;
          var m =
              new Message(
                  ++ids, producer, topic, output.order(), output.amount(), topic, p, offset);
          var groups = new LinkedHashMap<String, List<Consumer>>();
          for (var c : policy.consumers())
            if (c.events().contains(topic))
              groups.computeIfAbsent(c.group(), k -> new ArrayList<>()).add(c);
          groups.forEach(
              (group, members) -> {
                var d = new Delivery(m, members.get(p % members.size()));
                var lane = lanes.computeIfAbsent(d.key, k -> new ArrayDeque<>());
                lane.add(d);
                depths.put(d.key, lane.size());
                if (lane.size() == 1) d.schedule(0);
              });
          record("PUBLISH", m, null, 0, "", List.of());
        });
  }

  private void record(
      String type, Message m, Consumer c, int attempt, String failure, List<Violation> violations) {
    last =
        new Operation(
            ++sequence,
            clock.now(),
            type,
            m,
            c == null ? "" : c.name(),
            c == null ? "" : c.group(),
            attempt,
            failure,
            state,
            violations,
            Map.copyOf(offsets),
            Map.copyOf(depths),
            Map.copyOf(offline));
  }

  private final class Delivery {
    final Message m;
    final Consumer c;
    final String key, name;
    int attempt;
    long generation;
    boolean duplicate;

    Delivery(Message m, Consumer c) {
      this.m = m;
      this.c = c;
      name = c.name();
      key = c.group() + "/" + m.topic() + "/" + m.partition();
    }

    Rule rule(Fault fault) {
      for (var r : policy.rules()) if (r.fault() == fault && r.matches(name, m, attempt)) return r;
      return null;
    }

    void log(String type, String failure) {
      record(type, m, c, attempt, failure, List.of());
    }

    void schedule(long delay) {
      attempt++;
      var rule = rule(Fault.DELAY);
      long jitter = policy.jitterMs() == 0 ? 0 : random.nextLong(policy.jitterMs() + 1L);
      clock.schedule(
          delay + jitter,
          () -> {
            if (rule == null) deliver();
            else {
              log("DELAY", "DELAY");
              clock.schedule(rule.delay(), this::deliver);
            }
          });
    }

    void deliver() {
      if (offline.containsKey(name)) {
        log("WAIT", "OFFLINE");
        clock.schedule(Math.max(1, offline.get(name) - clock.now()), this::deliver);
        return;
      }
      generation = generations.getOrDefault(name, 0L);
      for (var f : List.of(Fault.UNAVAILABLE, Fault.CRASH_BEFORE)) {
        if (rule(f) != null) {
          stop(rule(f));
          return;
        }
      }
      log("DELIVER", "");
      clock.schedule(c.processingMs(), this::process);
    }

    void stop(Rule rule) {
      boolean crash = rule.fault() != Fault.UNAVAILABLE;
      if (crash) {
        generations.merge(name, 1L, Long::sum);
        memory.remove(name);
      }
      offline.put(name, clock.now() + rule.delay());
      log(crash ? "CRASH" : "UNAVAILABLE", rule.fault().name());
      clock.schedule(
          rule.delay(),
          () -> {
            offline.remove(name);
            log(crash ? "RESTART" : "AVAILABLE", "");
            clock.schedule(0, this::retry);
          });
    }

    boolean interrupted() {
      if (generation == generations.getOrDefault(name, 0L)) return false;
      log("ABORT", "CRASH");
      clock.schedule(0, this::retry);
      return true;
    }

    void process() {
      if (interrupted()) return;
      if (rule(Fault.FAIL) != null) {
        log("FAILED", "FAIL");
        clock.schedule(0, this::retry);
        return;
      }
      var update = new HashMap<>(state);
      var result =
          handler.process(name, m, update, memory.computeIfAbsent(name, k -> new HashMap<>()));
      state = Map.copyOf(update);
      var violations = checks.stream().flatMap(check -> check.check(m, state).stream()).toList();
      record("PROCESS", m, c, attempt, "", violations);
      result.outputs().forEach(out -> publish(name, out, 0));
      clock.schedule(
          0,
          () -> {
            if (interrupted()) return;
            if (rule(Fault.CRASH_AFTER) != null) stop(rule(Fault.CRASH_AFTER));
            else if (!result.acknowledge()) {
              log("NACK", "NACK");
              clock.schedule(0, this::retry);
            } else finish(false);
          });
    }

    void retry() {
      if (attempt > policy.retries()) finish(true);
      else {
        log("RETRY", "");
        schedule(policy.backoffMs());
      }
    }

    void finish(boolean dead) {
      offsets.put(key, m.offset());
      if (dead) deadLetters.add(m);
      if (!dead && !duplicate && rule(Fault.DUPLICATE) != null) {
        duplicate = true;
        log("ACK", "");
        clock.schedule(
            0,
            () -> {
              log("DUPLICATE", "DUPLICATE");
              schedule(0);
            });
        return;
      }
      var lane = lanes.get(key);
      lane.remove();
      depths.put(key, lane.size());
      log(dead ? "DLQ" : "ACK", dead ? "EXHAUSTED" : "");
      if (!lane.isEmpty()) lane.getFirst().schedule(0);
    }
  }
}
