# Simulation semantics

## Time, delivery and ownership

All times are integer virtual milliseconds. Clockwork orders callbacks first by due time and then by a strictly increasing insertion ticket. Scheduling at delay zero puts a callback behind previously queued callbacks for that time. Publication order, consumer list order and handler output order are significant. Java Random is seeded once per broker. A positive jitterMs adds a uniform delay from zero through jitterMs on each scheduled delivery attempt. No thread sleeps advance virtual time.

An event name is its topic. All topics share one partition count. Order n maps to (n − 1) modulo that count. Each topic-partition has consecutive zero-based offsets assigned at publication. For each subscribing group, the partition index modulo the number of subscribed members selects a consumer in configuration order. A group receives one copy per publication. Sharing a group can therefore suppress fan-out.

A lane is a group, topic and partition. Only its head can be in flight. Retry and explicit duplicate delivery retain the head, so subsequent offsets wait. Independent lanes can overlap, including on the same consumer. Depth includes in-flight work. Offset is the last acknowledged or dead-lettered offset. An unseen lane has no committed offset. There is no global order across topics or partitions.

DELIVER schedules PROCESS after the consumer’s processing time. PROCESS replaces committed business data and schedules outgoing publications before its ACK callback. The callback can instead encounter a crash or a negative acknowledgement. Output publication may therefore precede acknowledgement. PUBLISH records have an empty consumer and group and attempt 0. Delivery attempts start at 1.

## Failure rules

Match the consumer name and event exactly. Order and attempt use 0 as a wildcard. Within each fault type the first matching rule wins. Different stages run in this order.

| Fault | Effect |
| --- | --- |
| DELAY | Add delay milliseconds before delivery, including on a retry if matched |
| UNAVAILABLE | Stop new deliveries to this consumer for delay milliseconds, keep memory and retry the triggering message |
| CRASH_BEFORE | Crash before the handler runs |
| FAIL | Fail after processing time without running the handler or committing its update |
| CRASH_AFTER | Crash after the handler commits and emits outputs, before ACK |
| DUPLICATE | After ACK, inject one extra delivery of this offset in this group with an incremented attempt |

A crash clears volatile consumer memory, invalidates other in-flight callbacks via a generation number, and schedules RESTART after delay milliseconds. Durable business data, emitted messages and committed offsets survive. Invalidated operations abort when their next callback runs. During downtime other deliveries wait. Temporary unavailability permits existing in-flight work to finish. A simultaneous wait at the recovery timestamp can advance by 1 ms to avoid a zero-delay loop.

Retries use a fixed backoff plus configured jitter. With two retries a normal failing delivery gets three attempts. The duplicate injection itself is permitted once even if retries are exhausted. Its attempt number counts toward any subsequent retries. Exhaustion appends DLQ with the original message, advances the offset and releases the lane. Inspect DLQ records in history or call Broker.deadLetters. There is no automated redrive.

## Business checks

OrderCreated charges the ledger or emits PaymentFailed. Successful payment triggers a reservation. Rejection or payment failure cancels the order. Payment refunds only a charged order. A reservation confirms the order, leading to shipment and notification. Notification also listens for cancellation and refunds. The durable deduplication key combines order, consumer and event type. The intentionally unsafe mode skips that key only for charging. Other consumers still deduplicate.

Checks run after each successful handler call, including a deduplicated call. They inspect the affected order and shared stock for excess charges, excess refunds, negative stock, shipping without payment, shipping a cancelled order and multiple reservations. A violation belongs to the triggering PROCESS sequence. Persistent violations may appear at more than one sequence. The timeline shows the full before and after values. Some checks are defensive and require a modified handler to trigger.

## Boundaries

This is an at-least-once simulation with static membership. It omits broker protocols, real worker threads, leases, rebalancing, replication, log retention, seeks, transactional outboxes and exactly-once guarantees. Configuration is fixed at run creation. Input comes from local JSON or Java code. No user-supplied scripts run in the server. The example accepts only its five services and their supported subscriptions. Custom topics and handlers use the Java library.

Use one backend process per database. The server serializes controls, persistence, replay and stream sends. Slow clients and long traces can reduce wall-clock throughput. A manual step reconstructs the prefix, so many manual steps are more expensive than continuous execution. The UI loads the selected history in memory and the dashboard lists all runs. There is no automated pruning. Use a dedicated database and manage retention locally.
