package dev.replayforge;

import static dev.replayforge.Model.*;

import java.util.*;
import org.slf4j.*;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
@EnableScheduling
class Runner {
  record Update(boolean running, Operation operation, String error) {}

  private record Active(Broker broker, int speed, long due) {}

  private static final Logger log = LoggerFactory.getLogger(Runner.class);
  private final History history;
  private final Map<UUID, Active> active = new HashMap<>();
  private final Map<UUID, Set<SseEmitter>> listeners = new HashMap<>();

  Runner(History history) {
    this.history = history;
  }

  synchronized SseEmitter subscribe(UUID id) {
    history.get(id);
    var stream = new SseEmitter(0L);
    listeners.computeIfAbsent(id, k -> new HashSet<>()).add(stream);
    stream.onCompletion(() -> remove(id, stream));
    heartbeat(id, stream);
    return stream;
  }

  @Scheduled(fixedDelay = 15000)
  synchronized void keepAlive() {
    for (var id : List.copyOf(listeners.keySet()))
      for (var stream : List.copyOf(listeners.get(id))) heartbeat(id, stream);
  }

  private void heartbeat(UUID id, SseEmitter stream) {
    try {
      stream.send(SseEmitter.event().comment("connected"));
    } catch (Exception ex) {
      remove(id, stream);
    }
  }

  private synchronized void remove(UUID id, SseEmitter stream) {
    var set = listeners.get(id);
    if (set != null && set.remove(stream) && set.isEmpty()) listeners.remove(id);
  }

  private void send(UUID id, Operation op, String error) {
    for (var stream : List.copyOf(listeners.getOrDefault(id, Set.of()))) {
      try {
        stream.send(new Update(active.containsKey(id), op, error));
      } catch (Exception e) {
        remove(id, stream);
      }
    }
  }

  synchronized boolean running(UUID id) {
    return active.containsKey(id);
  }

  synchronized UUID command(UUID id, String action, int speed) {
    if (speed < 1 || speed > 40) throw new IllegalArgumentException("Speed must be 1–40");
    var run = history.get(id);
    var previous = active.get(id);
    switch (action) {
      case "reset", "pause" -> {
        active.remove(id);
        if (previous != null) previous.broker.pause();
        send(id, null, "");
        if (action.equals("reset")) return history.create(run.scenario());
      }
      case "step", "start", "resume" -> {
        if (run.complete())
          throw new IllegalArgumentException("Run finished. Reset to start again.");
        if (previous != null && action.equals("step"))
          throw new IllegalArgumentException("Pause before stepping");
        var broker = previous == null ? restore(run) : previous.broker;
        if (action.equals("step")) persist(id, broker, broker.step());
        else {
          broker.start();
          active.put(id, new Active(broker, speed, System.nanoTime()));
          send(id, null, "");
        }
      }
      default -> throw new IllegalArgumentException("Unknown action");
    }
    return id;
  }

  private Broker restore(History.Summary run) {
    var b = run.scenario().build();
    var trace = history.read(run.id(), 0);
    var result = Replay.verify(b, trace, false);
    if (trace.size() != run.steps() || result.mismatch() != null || b.done())
      throw new IllegalArgumentException(
          "Recorded prefix differs. Inspect replay before continuing.");
    return b;
  }

  private void persist(UUID id, Broker b, Operation op) {
    history.append(id, op, b.done());
    if (b.done()) active.remove(id);
    send(id, op, "");
  }

  @Scheduled(fixedDelay = 15)
  synchronized void pump() {
    for (var id : List.copyOf(active.keySet())) {
      var a = active.get(id);
      long now = System.nanoTime();
      if (now - a.due < 0) continue;
      try {
        active.put(id, new Active(a.broker, a.speed, now + 1_000_000_000L / a.speed));
        persist(id, a.broker, a.broker.tick());
      } catch (RuntimeException ex) {
        log.error("Run {} paused at last durable operation", id, ex);
        active.remove(id);
        send(id, null, "Execution stopped. Check the server log and resume.");
      }
    }
  }

  synchronized Replay replay(UUID id) {
    var run = history.get(id);
    return Replay.verify(run.scenario().build(), history.read(id, 0), run.complete());
  }
}
