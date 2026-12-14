# ReplayForge

Reproduce a double charge, inspect the commit that caused it, and check whether a fix survives the same delivery schedule. ReplayForge runs a deterministic Java broker, five simulated order services and a local trace viewer. PostgreSQL stores scenario snapshots and operation histories. The simulator has no external side effects.

![ReplayForge tracking a payment crash while inventory continues](docs/workspace.png)

## Run locally

Install a **JDK 21**, **Node.js 22.12+** with npm, and **PostgreSQL 16** with its client tools. Start PostgreSQL. The initial build needs network access to package registries. The installed application uses only the JVM and local PostgreSQL. No global Gradle installation is needed.

In a shell with PostgreSQL administration access, create a dedicated owner and database once. Choose a local password when prompted.

```sh
createuser --pwprompt replayforge
createdb --owner=replayforge replayforge
```

On Linux with peer authentication, run those commands as the postgres OS user. Return to your normal user and the repository root. Use Bash for the following commands.

```sh
read -rs -p 'Database password: ' DB_PASSWORD
export DB_PASSWORD
(cd frontend && npm ci && npm run build)
./gradlew -PwithUi :backend:installDist
backend/build/install/backend/bin/backend
```

Open [127.0.0.1:8090](http://127.0.0.1:8090). Flyway creates the tables. Stop with Ctrl+C. Restart the last command to reopen runs. On Windows use gradlew.bat and the generated backend.bat launcher. Rebuild both parts after frontend changes.

| Variable | Default |
| --- | --- |
| DB_URL | jdbc:postgresql://localhost/replayforge |
| DB_USER | replayforge |
| DB_PASSWORD | empty |
| PORT | 8090 |

A connection refusal usually means the server or PostgreSQL is stopped. For a login failure, test the same credentials with `psql -h localhost -U replayforge -d replayforge`. Use an empty schema owned by the application role. Keep the API bound to loopback. It is intended for one trusted local developer and has no authentication.

## Investigate your first failure

1. The workspace opens on **Duplicate payment**. Click **Start**, or use **Step** to advance one operation at a time. The speed selector controls wall-clock presentation. The timer shows virtual time.
2. Watch Payment go offline after writing 4,900 cents. Inventory can process the emitted event while Payment is down. Expand the consumer offsets to inspect the unacknowledged lane.
3. In **Timeline**, filter Failure to **Invariant**. Expand the first match. The charge jumps from 4,900 to 9,800 cents on the second delivery of the same event. Further checks can report the same broken condition.
4. In **Replay**, choose **Verify replay**. A fresh broker re-executes the stored input. Step or scrub to compare operation fields, offsets and business state. A divergence links to the first mismatching pair.
5. Switch to **Idempotent payment** in the workspace. Retry now sees a durable marker and skips the charge. Compare the runs in **Dashboard**.

**Scenario builder** loads templates and saved configurations. Click a service to edit its subscriptions, consumer group and processing time. Add a rule for a particular consumer, event, order and attempt. Save by name, export the draft to JSON or import and save a validated JSON file. Saving replaces a user scenario of the same name. Built-ins and existing run snapshots remain unchanged. **Open workspace** creates a fresh run. **Reset** preserves the old history and creates another run.

| Importable demo | What to look for |
| --- | --- |
| [Successful order](docs/scenarios/0.json) | One charge, reservation, shipment and notification |
| [Duplicate payment](docs/scenarios/1.json) | Crash after commit, redelivery and a doubled charge |
| [Idempotent payment](docs/scenarios/2.json) | Same failure, one charge |
| [Inventory compensation](docs/scenarios/3.json) | No stock, cancellation, full refund |
| [Partition skew](docs/scenarios/4.json) | Payment order 2, 1, 3 with FIFO preserved within partition 0 |
| [Dead letter](docs/scenarios/5.json) | Three failed attempts, two retries and a DLQ record |

## Develop and verify

For hot reload, run `./gradlew :backend:run` with the database environment above. In a second shell run `cd frontend && npm ci && npm run dev`. Vite proxies /api to port 8090. Use [127.0.0.1:5173](http://127.0.0.1:5173).

```sh
./gradlew :engine:test :examples:test   # no database
./gradlew test                         # includes Spring, Mockito and PostgreSQL
./gradlew :engine:benchmark
(cd frontend && npm run build)
```

Use a separate local test database by setting DB_URL before starting the test server and Gradle tests. Flyway migrates it, and transactional Java integration tests roll back their data. With the API running on 8090, run the browser tests below. They create real simulations and save a scenario named Browser test. Playwright starts Vite if needed.

```sh
cd frontend
npx playwright install chromium
npm test
```

Alternatively set CHROMIUM to your existing Chromium executable and skip browser installation. Java reports are in each module’s build/reports/tests/test directory.

## Design and limits

- [Architecture, library example and deterministic replay](docs/design.md)
- [Simulation semantics and limitations](docs/semantics.md)
- [HTTP API and live stream](docs/api.md)
- [Measured benchmark](docs/benchmark.md)

The UI focuses on small order scenarios with at most 25 orders. The engine can run independently on larger synthetic workloads. Each recorded operation includes a full state snapshot. Large traces increase database, browser and replay costs. The project does not implement a network broker, live application instrumentation, automated schedule exploration or model checking.

Contributions should include a reproducible scenario and a deterministic test. Keep simulation logic independent of frameworks. Released under the [MIT license](LICENSE).
