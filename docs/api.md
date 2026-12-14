# REST and Server-Sent Events

Base URL is http://127.0.0.1:8090/api. Use JSON request bodies. Invalid input returns HTTP 400. A missing run returns 404. User-facing validation errors contain a detail field. Keep the service local.

| Method | Path | Result |
| --- | --- | --- |
| GET | /scenarios | Six built-ins followed by saved scenarios sorted by name |
| POST | /scenarios | Validate and upsert a complete scenario by name, returning its JSON |
| GET | /runs | Newest-first summaries including the immutable scenario snapshot |
| POST | /runs | Create a paused run from scenario JSON and return a JSON UUID string |
| GET | /runs/{id}?after=0 | Summary, running flag and operations with sequence greater than after |
| POST | /runs/{id}/control/start?speed=5 | Start or update speed in operations per wall second |
| POST | /runs/{id}/control/pause | Stop automatic advancement |
| POST | /runs/{id}/control/resume?speed=5 | Verify the recorded prefix and continue |
| POST | /runs/{id}/control/step | Execute one operation while paused |
| POST | /runs/{id}/control/reset | Pause the old run and return a fresh run UUID |
| POST | /runs/{id}/replay | Re-execute the recorded prefix and return actual, mismatch, expected and observed |
| GET | /runs/{id}/stream | Live text/event-stream updates |

Controls return the current UUID except reset, which returns the new UUID. Speed accepts 1–40 and defaults to 5. The scheduler targets this rate subject to local I/O and scheduling costs. Successful replay has null mismatch. Divergence has a 1-based mismatch index, the expected record and the newly observed record. A missing side is null. Replay does not append operations.

## Example session

Run from the repository root with curl and jq.

```sh
api=http://127.0.0.1:8090/api
curl -fsS "$api/scenarios" | jq '.[1]' > /tmp/payment.json
id=$(curl -fsS -H 'Content-Type: application/json' -d @/tmp/payment.json "$api/runs" | jq -r .)
run="$api/runs/$id"
curl -fsS -X POST "$run/control/step"
curl -fsS -X POST "$run/control/resume?speed=10"
curl -fsS "$run" | jq '.summary'
curl -fsS -X POST "$run/replay" | jq '{mismatch,expected,observed}'
```

For live events run `curl -N "$run/stream"` before starting or resuming. Each data frame is JSON with running, operation and error. A control update can have a null operation. Comment frames keep idle connections alive. On connection or reconnection, fetch the run after the last locally applied sequence, merge by sequence and ignore duplicates. The stream does not backfill. The database is authoritative.

## Payloads

Use [the crash fixture](scenarios/1.json) as the full input schema. All fields are required. Name is 1–100 characters and description at most 1000. Orders range from 1 to 25, amount from 1 to 1,000,000 cents and stock from 0 to 100,000. Set idempotent for safe charging and decline to simulate payment rejection.

Policy fields are partitions (1–8), retries (0–10), backoffMs, jitterMs, seed (a JavaScript safe integer), consumers and rules. Use each service once. Each consumer specifies name, group (1–32 letters, digits, hyphens or underscores), events (a subset of its built-in subscriptions) and processingMs. At most 20 rules are accepted. Rule order is 0 through the configured order count, attempt is 0 through retries + 2. All millisecond configuration values range from 0 through 60,000. See [fault matching](semantics.md).

Operation sequence and time are relative to a run. The nested message contains id, producer, event, order, amount, topic, partition and offset. Top-level consumer, group, attempt, type and failure describe the action. State, offsets, depths and offlineUntil are snapshots. Each violation contains entity, expected and observed.

Summaries count PROCESS operations, RETRY operations, records with a nonempty failure field (including delays, duplicates and DLQ), and invariant observations. Duration is the last virtual timestamp in milliseconds. Throughput divides processed by elapsed virtual seconds and is undefined at zero duration. These metrics describe the simulation, not host performance.
