# Standalone engine benchmark

Run `./gradlew :engine:benchmark` with a JDK 21. The benchmark schedules 100,000 publications at time zero on eight partitions with a single counter consumer, 1 ms processing time, jitter of 0–2 ms and seed 42. It checks that 100,000 handler calls produced exactly 400,000 operations (publish, deliver, process, acknowledge).

Measured on the development host (Linux x86-64, AMD EPYC 9V74, Corretto 21.0.13.1, maximum Java heap 512 MiB). Each row is a separate JVM invocation.

| Run | Elapsed | Highest sampled Java heap | Linux process peak RSS |
| --- | ---: | ---: | ---: |
| Initial | 0.751 s | 153.97 MiB | 216,908 KiB |
| After standalone reset support | 0.577 s | 153.55 MiB | 216,212 KiB |

System.nanoTime measures enqueue through final drain, excluding JVM startup and Gradle. MemoryMXBean samples used heap every 1,000 operations and may miss short peaks. Linux VmHWM includes JVM overhead. There is no warm-up. CPU sharing, JIT and garbage collection affect these measurements.

This workload constructs operation snapshots and retains only the latest operation. It does not benchmark durable recording, REST, SSE, growing order state or rendering a 400,000-row timeline. The interactive application deliberately caps presentation speed.
