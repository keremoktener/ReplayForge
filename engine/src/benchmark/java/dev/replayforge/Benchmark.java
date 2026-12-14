package dev.replayforge;

import static dev.replayforge.Model.*;

import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.util.*;

public final class Benchmark {
  public static void main(String[] args) throws Exception {
    var heap = ManagementFactory.getMemoryMXBean();
    var consumer = new Consumer("counter", "metrics", List.of("sample"), 1);
    var policy = new Policy(8, 2, 10, 2, 42, List.of(consumer), List.of());
    var b =
        new Broker(
            policy,
            (c, m, s, v) -> {
              s.merge("count", 1, Integer::sum);
              return Result.ack();
            },
            Map.of());
    long peak = 0, steps = 0;
    long start = System.nanoTime();
    for (int i = 1; i <= 100_000; i++) b.publish("source", new Output("sample", i, 1), 0);
    b.start();
    while (b.tick() != null) {
      if (++steps % 1000 == 0) peak = Math.max(peak, heap.getHeapMemoryUsage().getUsed());
    }
    long elapsed = System.nanoTime() - start;
    if (steps != 400_000 || b.state().get("count") != 100_000) throw new AssertionError();
    System.out.printf(
        Locale.ROOT,
        "100000 messages, %d operations, %.3f s, %.2f MiB sampled peak heap%n",
        steps,
        elapsed / 1e9,
        peak / 1048576.0);
    var path = Path.of("/proc/self/status");
    if (Files.exists(path))
      Files.readAllLines(path).stream()
          .filter(s -> s.startsWith("VmHWM"))
          .forEach(System.out::println);
  }
}
