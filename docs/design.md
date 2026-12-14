# Architecture and replay

## Dependency direction

- **engine** is a Java 21 library with no runtime dependencies. Clockwork owns virtual time. Broker owns delivery queues, consumer memory, committed data, offsets and the current operation. Model supplies values and the Handler and Invariant interfaces.
- **examples** depends on engine. Scenario validates inputs, creates a fresh seeded broker and schedules OrderCreated messages. Commerce implements the handlers and checks. Each event carries an integer order ID and integer amount in cents. Stock is one shared SKU.
- **backend** depends on examples. Spring MVC exposes Api. Runner serializes commands and scheduler callbacks. The real scheduler limits display speed only. History uses JDBC and Flyway to persist records. Logs go to stdout in ECS JSON.
- **frontend** talks only to /api. The last recorded operation supplies the virtual clock, offsets, availability and depth. The graph uses scenario subscriptions and highlights current traffic. Secondary error and compensation routes appear when active. Dashboard counts come from stored runs. The server can serve Vite’s build directly.

## Standalone use

Build with `./gradlew :engine:jar`. Add engine/build/libs/engine.jar to the classpath. The following code runs without Spring or PostgreSQL.

```java
import dev.replayforge.Broker;
import static dev.replayforge.Model.*;
import java.util.List;
import java.util.Map;

class Example {
    public static void main(String[] args) {
        var worker = new Consumer("ledger", "billing", List.of("Invoice"), 5);
        var policy = new Policy(2, 2, 50, 3, 42, List.of(worker), List.of());
        var broker = new Broker(policy, (name, message, state, memory) -> {
            state.merge("total", message.amount(), Integer::sum);
            return Result.ack();
        }, Map.of());
        broker.publish("checkout", new Output("Invoice", 1, 750), 0);
        broker.start();
        while (!broker.done()) System.out.println(broker.tick());
    }
}
```

Use one owner thread. A handler updates a private copy of committed data and may return output messages. The per-consumer memory map lasts until crash or reset. Return a Result with acknowledge false to request redelivery after the state update. An unexpected Java exception stops the run. Model recoverable processing faults with a FAIL rule. Keep handlers and invariant implementations deterministic and free of external mutable state. Avoid unordered iteration for output generation. Register additional invariants through the Broker constructor. Return an ordered list of violations or an empty list.

pause disables tick. step executes one queued operation even when paused. start and resume enable tick. reset clears pending publications and restores initial data, counters and RNG. Enqueue the inputs again. Scenario.build does this automatically for the order application.

## Recording and recovery

The database assigns each run a UUID. The scenario JSON including ordered subscriptions, rules and seed is copied into the run. Operation identity is the composite key (run UUID, sequence). Message IDs start at 1 in each run. A redelivery retains its ID. Each database transaction appends one JSONB operation and updates summary counters with a guard on the previous sequence. No update is sent over SSE until persistence succeeds.

The post-operation record contains committed state, offsets, outstanding lane depths, unavailable consumers and all check failures. The prior record supplies the before view. Initial state is the configured stock. The pending queue and volatile maps are reconstructed by execution. Pauses, speed, HTTP calls, UUID and creation time are outside simulated history.

A replay constructs a fresh broker, schedules initial inputs and steps it once per recorded operation. Java record equality compares all fields, including state and broker maps by value. Map key order and JSON whitespace cannot affect verification. The verifier returns the executed prefix and the first unequal pair, including missing or extra operations for a completed run. A partial run verifies only the durable prefix. The final operation contains the final business state.

After a restart, unfinished runs are paused. Resume and manual step reconstruct and verify the prefix before appending. Reset forks a new empty run from the same configuration. A persistence error discards the active broker, leaving the last committed prefix available. The schema stores data, not the original compiled program. Use the same implementation revision for faithful replay. Changing semantics may produce a divergence. Incompatible JSON schemas require migration.

## Extension points

New handlers and invariants can reuse the broker. The current scheduler has one deterministic ordering policy. To experiment with additional policies later, isolate selection in Clockwork and persist the policy version and its inputs. The current implementation explores only the supplied configuration.
