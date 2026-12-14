import { useState, useEffect } from "react";
import { createRoot } from "react-dom/client";
import {
  LayoutDashboard,
  SlidersHorizontal,
  Workflow,
  ListTree,
  History,
  Play,
  Pause,
  StepForward,
  RotateCcw,
  Timer,
  Plus,
  ArrowUpRight,
  ChevronRight,
  Activity,
  Repeat2,
  TriangleAlert,
  ShieldAlert,
  X,
  Database,
  Layers,
  FastForward,
} from "lucide-react";
import "@xyflow/react/dist/style.css";
import "./style.css";
import {
  api,
  type Scenario,
  type Summary,
  type View,
  type Replay,
  sum,
  ms,
} from "./data";
import { Graph, Consumers } from "./Graph";
import { Builder } from "./Builder";
import { Trace, Comparison } from "./Trace";

const pages = [
  "Dashboard",
  "Scenario builder",
  "Workspace",
  "Timeline",
  "Replay",
];
const icons = [LayoutDashboard, SlidersHorizontal, Workflow, ListTree, History];
function App() {
  const [page, go] = useState(2);
  const [list, catalog] = useState<Scenario[]>([]);
  const [runs, history] = useState<Summary[]>([]);
  const [draft, edit] = useState<Scenario>();
  const [id, select] = useState("");
  const [view, show] = useState<View>();
  const [error, warn] = useState("");
  const [busy, wait] = useState(false);
  const [speed, rate] = useState(5);
  const [result, compare] = useState<Replay>();
  const fail = (e: unknown) => warn(e instanceof Error ? e.message : String(e));
  async function refresh() {
    const [s, r] = await Promise.all([
      api<Scenario[]>("scenarios"),
      api<Summary[]>("runs"),
    ]);
    catalog(s);
    history(r);
  }
  useEffect(() => {
    refresh().catch(fail);
  }, []);
  useEffect(() => {
    if (!id) return;
    let disposed = false;
    const sync = () =>
      api<View>("runs/" + id)
        .then((v) => {
          if (!disposed)
            show((old) =>
              old?.summary.id === id &&
              old.operations.length > v.operations.length
                ? old
                : v,
            );
        })
        .catch(fail);
    sync();
    const stream = new EventSource("/api/runs/" + id + "/stream");
    stream.onopen = sync;
    stream.onmessage = (event) => {
      if (disposed) return;
      const { operation: o, running, error } = JSON.parse(event.data);
      if (error) warn(error);
      show((old) =>
        !old
          ? old
          : {
              ...old,
              running,
              operations:
                o && o.sequence === old.operations.length + 1
                  ? [...old.operations, o]
                  : old.operations,
            },
      );
      if (!running) {
        sync();
        refresh().catch(fail);
      }
    };
    stream.onerror = () => {
      if (!disposed) sync();
    };
    return () => {
      disposed = true;
      stream.close();
    };
  }, [id]);
  const latest = view?.summary.id === id ? view.summary : undefined;
  const scenario = latest?.scenario || draft || list[1];
  const ops = view?.operations || [],
    last = ops.at(-1),
    running = !!view?.running,
    complete = !!latest?.complete;
  function open(key: string, p = 2) {
    if (key !== id) {
      show(undefined);
      select(key);
      compare(undefined);
    }
    go(p);
  }
  async function task(action: () => Promise<void>) {
    warn("");
    wait(true);
    try {
      await action();
    } catch (e) {
      fail(e);
    } finally {
      wait(false);
    }
  }
  function launch(s: Scenario) {
    task(async () => {
      const key = await api<string>("runs", s);
      edit(s);
      open(key);
      await refresh();
    });
  }
  function control(action: string, n = speed) {
    task(async () => {
      const key = id || (await api<string>("runs", scenario));
      const next = await api<string>(
        "runs/" + key + "/control/" + action + "?speed=" + n,
        {},
      );
      open(next);
      compare(undefined);
      await refresh();
    });
  }
  function navigate(i: number) {
    if (i === 1) edit(scenario);
    if (i === 0) refresh().catch(fail);
    go(i);
  }
  const totals = (
    k: "processed" | "retries" | "failures" | "violations" | "duration",
  ) => sum(runs.map((r) => r[k]));
  const metrics = [
    ["Events processed", totals("processed"), Activity, "blue"],
    ["Retries", totals("retries"), Repeat2, "purple"],
    ["Fault records", totals("failures"), TriangleAlert, "gold"],
    ["Invariant failures", totals("violations"), ShieldAlert, "danger"],
  ] as const;
  const runPicker = (
    <select
      aria-label="Execution"
      value={id}
      onChange={(e) => open(e.target.value, page)}
    >
      <option value="" disabled>
        Select execution
      </option>
      {runs.map((r) => (
        <option key={r.id} value={r.id}>
          {r.scenario.name} · {r.id.slice(0, 8)}
        </option>
      ))}
    </select>
  );
  return (
    <>
      <header>
        <div className="shell">
          <button className="logo" onClick={() => navigate(0)}>
            <span>
              <FastForward size={20} fill="currentColor" />
            </span>
            ReplayForge
          </button>
          <nav>
            {pages.map((v, i) => {
              const Icon = icons[i];
              return (
                <button
                  key={v}
                  className={page === i ? "chosen" : ""}
                  onClick={() => navigate(i)}
                >
                  <Icon />
                  {v}
                </button>
              );
            })}
          </nav>
          <span className="local">
            <Database />
            Local
          </span>
        </div>
      </header>
      <main className="shell stack">
        {error && (
          <div className="alert">
            {error}
            <button onClick={() => warn("")}>
              <X />
            </button>
          </div>
        )}
        {!list.length ? (
          <div className="empty">
            {error ? (
              <button onClick={() => refresh().catch(fail)}>
                Retry connection
              </button>
            ) : (
              "Connecting to ReplayForge…"
            )}
          </div>
        ) : (
          <>
            <div className="heading">
              <div>
                <h1>
                  {page === 2
                    ? "Simulation workspace"
                    : page === 3
                      ? "Execution timeline"
                      : page === 4
                        ? "Replay viewer"
                        : pages[page]}
                </h1>
                {page === 2 ? (
                  <p>{scenario.description}</p>
                ) : page === 0 ? (
                  <p>Execution history across your local simulations.</p>
                ) : null}
              </div>
              {page === 0 ? (
                <button className="primary" onClick={() => navigate(1)}>
                  <Plus />
                  New scenario
                </button>
              ) : page > 2 ? (
                runPicker
              ) : page === 2 ? (
                <button onClick={() => navigate(1)}>
                  <SlidersHorizontal />
                  Edit scenario
                </button>
              ) : null}
            </div>
            {page === 0 && (
              <>
                <div className="metrics">
                  {metrics.map(([label, n, Icon, tone]) => (
                    <section className="panel padded" key={label}>
                      <h3>
                        <Icon className={tone} />
                        {label}
                      </h3>
                      <strong>{n.toLocaleString()}</strong>
                    </section>
                  ))}
                </div>
                <section className="panel">
                  <div className="bar">
                    <h3>
                      <History />
                      Recent simulations
                    </h3>
                    <span className="small">Throughput per virtual second</span>
                  </div>
                  {!runs.length ? (
                    <div className="empty">
                      Run a built-in scenario below to record your first trace.
                    </div>
                  ) : (
                    <table>
                      <thead>
                        <tr>
                          {[
                            "Scenario",
                            "Started",
                            "Status",
                            "Processed",
                            "Duration",
                            "Events/s",
                            "Violations",
                            "",
                          ].map((k) => (
                            <th key={k}>{k}</th>
                          ))}
                        </tr>
                      </thead>
                      <tbody>
                        {runs.map((r) => (
                          <tr key={r.id}>
                            <td>
                              <button
                                className="link"
                                onClick={() => open(r.id)}
                              >
                                {r.scenario.name}
                              </button>
                            </td>
                            <td>{new Date(r.created).toLocaleString()}</td>
                            <td>{r.complete ? "Complete" : "In progress"}</td>
                            <td>{r.processed}</td>
                            <td>{r.duration} ms</td>
                            <td>
                              {r.duration
                                ? ((r.processed * 1000) / r.duration).toFixed(1)
                                : "—"}
                            </td>
                            <td className={r.violations ? "danger" : ""}>
                              {r.violations}
                            </td>
                            <td>
                              <button onClick={() => open(r.id, 4)}>
                                Replay <ArrowUpRight />
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  )}
                </section>
                <h2>Scenario library</h2>
                <div className="cards">
                  {list.map((v, i) => (
                    <button
                      key={i}
                      className="panel padded card"
                      onClick={() => launch(v)}
                    >
                      <h3>
                        <Layers className="blue" />
                        {v.name}
                        <ChevronRight />
                      </h3>
                      <p>{v.description}</p>
                    </button>
                  ))}
                </div>
              </>
            )}
            {page === 1 && (
              <Builder
                catalog={list}
                initial={draft || scenario}
                launch={launch}
                refresh={refresh}
                fail={fail}
              />
            )}
            {id && !latest && page > 1 ? (
              <div className="empty">Loading recorded operations…</div>
            ) : page === 2 ? (
              <>
                <section className="panel control">
                  <div className="tools">
                    <select
                      aria-label="Scenario"
                      value=""
                      disabled={running || busy}
                      onChange={(e) => {
                        edit(list[+e.target.value]);
                        open("");
                      }}
                    >
                      <option value="" disabled>
                        {scenario.name}
                      </option>
                      {list.map((s, i) => (
                        <option key={i} value={i}>
                          {i >= 6 ? "Saved · " : ""}
                          {s.name}
                        </option>
                      ))}
                    </select>
                    <span className="status">
                      <i className={running ? "" : complete ? "" : "amber"} />
                      {complete
                        ? "Complete"
                        : running
                          ? "Running"
                          : ops.length
                            ? "Paused"
                            : "Ready"}
                    </span>
                  </div>
                  <div className="tools">
                    <button
                      disabled={busy || complete}
                      className="primary"
                      onClick={() =>
                        control(
                          running ? "pause" : ops.length ? "resume" : "start",
                        )
                      }
                    >
                      {running ? <Pause /> : <Play fill="currentColor" />}
                      {running
                        ? "Pause"
                        : ops.length && !complete
                          ? "Resume"
                          : "Start"}
                    </button>
                    <button
                      disabled={running || busy || complete}
                      onClick={() => control("step")}
                    >
                      <StepForward />
                      Step
                    </button>
                    <button
                      disabled={!id || busy}
                      onClick={() => control("reset")}
                    >
                      <RotateCcw />
                      Reset
                    </button>
                    <select
                      aria-label="Playback speed"
                      value={speed}
                      onChange={(e) => {
                        const n = +e.target.value;
                        rate(n);
                        if (running) control("resume", n);
                      }}
                    >
                      {[1, 2, 5, 10, 20, 40].map((n) => (
                        <option key={n} value={n}>
                          {n} ops/s
                        </option>
                      ))}
                    </select>
                  </div>
                  <div className="clock">
                    <Timer />
                    <code>{ms(last?.time || 0)}</code>
                  </div>
                </section>
                <Graph scenario={scenario} ops={ops} running={running} />
                <div className="split">
                  <Trace ops={ops} stock={scenario.stock} more={() => go(3)} />
                  <Consumers scenario={scenario} last={last} />
                </div>
              </>
            ) : page >= 3 && !id ? (
              <div className="empty">
                Select a recorded execution or{" "}
                <button onClick={() => go(2)}>Open workspace</button>
              </div>
            ) : page === 3 ? (
              <Trace key={id} ops={ops} stock={scenario.stock} />
            ) : page === 4 ? (
              <Comparison
                key={id}
                ops={ops}
                result={result}
                verify={() =>
                  task(async () =>
                    compare(await api<Replay>("runs/" + id + "/replay", {})),
                  )
                }
              />
            ) : null}
          </>
        )}
      </main>
    </>
  );
}
createRoot(document.getElementById("root")!).render(<App />);
