import { useState } from "react";
import { Plus, Trash2, Download, Upload, Save, Play } from "lucide-react";
import { type Scenario, api } from "./data";
import { Graph, SymbolIcon } from "./Graph";
type Props = {
  catalog: Scenario[];
  initial: Scenario;
  launch: (s: Scenario) => void;
  refresh: () => Promise<void>;
  fail: (e: unknown) => void;
};
export function Builder({ catalog, initial, launch, refresh, fail }: Props) {
  const [s, set] = useState(() => structuredClone(initial));
  const [saved, notice] = useState(false);
  const [service, choose] = useState("Payment");
  const p = s.policy,
    c = p.consumers.find((v) => v.name === service)!;
  function change() {
    notice(false);
    set({ ...s });
  }
  const num = (
    label: string,
    value: number,
    update: (v: number) => void,
    min = 0,
    max = 60000,
  ) => (
    <label>
      {label}
      <input
        type="number"
        required
        min={min}
        max={max}
        value={value}
        onChange={(e) => {
          update(+e.target.value);
          change();
        }}
      />
    </label>
  );
  async function save() {
    try {
      await api("scenarios", s);
      await refresh();
      notice(true);
    } catch (e) {
      fail(e);
    }
  }
  async function load(file?: File) {
    if (!file) return;
    try {
      const value = JSON.parse(await file.text());
      if (!value?.name) throw Error("Expected a scenario JSON object");
      set(await api<Scenario>("scenarios", value));
      await refresh();
      notice(true);
    } catch (e) {
      fail(e);
    }
  }
  return (
    <div className="stack">
      <div className="tools">
        <select
          aria-label="Load scenario"
          value=""
          onChange={(e) => {
            set(structuredClone(catalog[+e.target.value]));
            notice(false);
          }}
        >
          <option value="" disabled>
            Load scenario…
          </option>
          {catalog.map((v, i) => (
            <option key={i} value={i}>
              {i >= 6 ? "Saved · " : ""}
              {v.name}
            </option>
          ))}
        </select>
        <label className="button">
          <Upload />
          Import & save
          <input
            hidden
            type="file"
            accept=".json"
            onChange={(e) => load(e.target.files?.[0])}
          />
        </label>
        <a
          className="button"
          download="scenario.json"
          href={
            "data:application/json;charset=utf-8," +
            encodeURIComponent(JSON.stringify(s, null, 2))
          }
        >
          <Download />
          Export
        </a>
        <button onClick={save}>
          <Save />
          {saved ? "Saved" : "Save scenario"}
        </button>
        <button className="primary" onClick={() => launch(s)}>
          <Play />
          Open workspace
        </button>
      </div>
      <section className="panel padded">
        <div className="pair">
          <label>
            Name
            <input
              value={s.name}
              onChange={(e) => {
                s.name = e.target.value;
                change();
              }}
            />
          </label>
          <label>
            Expected outcome
            <input
              value={s.description}
              onChange={(e) => {
                s.description = e.target.value;
                change();
              }}
            />
          </label>
        </div>
        <div className="fields">
          {num("Orders", s.orders, (v) => (s.orders = v), 1, 25)}
          {num("Amount (¢)", s.amount, (v) => (s.amount = v), 1, 1000000)}
          {num("Initial stock", s.stock, (v) => (s.stock = v), 0, 100000)}
          {num(
            "Seed",
            p.seed,
            (v) => (p.seed = v),
            Number.MIN_SAFE_INTEGER,
            Number.MAX_SAFE_INTEGER,
          )}
          {num("Partitions", p.partitions, (v) => (p.partitions = v), 1, 8)}
          {num("Retries", p.retries, (v) => (p.retries = v), 0, 10)}
          {num("Backoff (ms)", p.backoffMs, (v) => (p.backoffMs = v))}
          {num("Jitter (ms)", p.jitterMs, (v) => (p.jitterMs = v))}
        </div>
        <div className="tools">
          <label>
            <input
              type="checkbox"
              checked={s.idempotent}
              onChange={() => {
                s.idempotent = !s.idempotent;
                change();
              }}
            />{" "}
            Idempotent payments
          </label>
          <label>
            <input
              type="checkbox"
              checked={s.decline}
              onChange={() => {
                s.decline = !s.decline;
                change();
              }}
            />{" "}
            Decline payments
          </label>
        </div>
      </section>
      <section className="panel">
        <div className="bar">
          <h3>Failure injection</h3>
          <button
            onClick={() => {
              p.rules.push({
                consumer: c.name,
                event: c.events[0] || "",
                fault: "FAIL",
                order: 1,
                attempt: 1,
                delay: 50,
              });
              change();
            }}
          >
            <Plus />
            Add rule
          </button>
        </div>
        <div className="padded">
          <p>
            Order or attempt 0 matches all. Delay sets downtime or delivery
            delay in virtual milliseconds.
          </p>
          {p.rules.map((r, i) => (
            <div className="fields" key={i}>
              <label>
                Consumer
                <select
                  value={r.consumer}
                  onChange={(e) => {
                    r.consumer = e.target.value;
                    r.event =
                      p.consumers.find((x) => x.name === r.consumer)!
                        .events[0] || "";
                    change();
                  }}
                >
                  {p.consumers.map((x) => (
                    <option key={x.name}>{x.name}</option>
                  ))}
                </select>
              </label>
              <label>
                Event
                <select
                  value={r.event}
                  onChange={(e) => {
                    r.event = e.target.value;
                    change();
                  }}
                >
                  {p.consumers
                    .find((x) => x.name === r.consumer)
                    ?.events.map((x) => (
                      <option key={x}>{x}</option>
                    ))}
                </select>
              </label>
              <label>
                Fault
                <select
                  value={r.fault}
                  onChange={(e) => {
                    r.fault = e.target.value;
                    change();
                  }}
                >
                  {[
                    "CRASH_BEFORE",
                    "CRASH_AFTER",
                    "FAIL",
                    "DUPLICATE",
                    "UNAVAILABLE",
                    "DELAY",
                  ].map((x) => (
                    <option key={x}>{x}</option>
                  ))}
                </select>
              </label>
              {num("Order", r.order, (v) => (r.order = v))}
              {num("Attempt", r.attempt, (v) => (r.attempt = v))}
              {num("Delay (ms)", r.delay, (v) => (r.delay = v))}
              <button
                aria-label="Delete rule"
                onClick={() => {
                  p.rules.splice(i, 1);
                  change();
                }}
              >
                <Trash2 />
              </button>
            </div>
          ))}
        </div>
      </section>
      <Graph
        scenario={s}
        key={JSON.stringify(p.consumers.map((c) => c.events))}
        onSelect={choose}
      />
      <section className="panel padded">
        <h3>
          <SymbolIcon name={service} />
          Topic subscriptions
        </h3>
        <div className="fields">
          <label>
            Service
            <select value={service} onChange={(e) => choose(e.target.value)}>
              {p.consumers.map((v) => (
                <option key={v.name}>{v.name}</option>
              ))}
            </select>
          </label>
          <label>
            Consumer group
            <input
              value={c.group}
              onChange={(e) => {
                c.group = e.target.value;
                change();
              }}
            />
          </label>
          {num("Processing (ms)", c.processingMs, (v) => (c.processingMs = v))}
        </div>
        <div className="tools">
          {catalog[0].policy.consumers
            .find((x) => x.name === service)!
            .events.map((event) => (
              <label key={event}>
                <input
                  type="checkbox"
                  checked={c.events.includes(event)}
                  onChange={() => {
                    c.events = c.events.includes(event)
                      ? c.events.filter((x) => x !== event)
                      : [...c.events, event];
                    change();
                  }}
                />{" "}
                {event}
              </label>
            ))}
        </div>
      </section>
    </div>
  );
}
