import { useState } from "react";
import {
  Activity,
  ArrowRight,
  ChevronLeft,
  ChevronRight,
  TriangleAlert,
  RotateCcw,
} from "lucide-react";
import { type Op, type Replay, ms } from "./data";
const json = (data: unknown) => <pre>{JSON.stringify(data, null, 2)}</pre>;
function badge(o: Op) {
  const tone = o.failure
    ? "danger"
    : o.type === "ACK"
      ? "mint"
      : o.type === "PROCESS"
        ? "purple"
        : o.type === "RETRY"
          ? "gold"
          : "blue";
  return <b className={"badge " + tone}>{o.type}</b>;
}
export function Trace({
  ops,
  stock,
  more,
}: {
  ops: Op[];
  stock: number;
  more?: () => void;
}) {
  const [filter, set] = useState<Record<string, string>>({});
  const [expanded, open] = useState(0);
  const fields: Record<string, (o: Op) => string[]> = {
    Service: (o) => [o.consumer, o.message.producer],
    Event: (o) => [o.message.event],
    Partition: (o) => [String(o.message.partition)],
    Failure: (o) => [o.failure, ...(o.violations.length ? ["Invariant"] : [])],
  };
  const rows = more
    ? ops.slice(-6).reverse()
    : ops.filter((o) =>
        Object.entries(fields).every(
          ([k, f]) => !filter[k] || f(o).includes(filter[k]),
        ),
      );
  return (
    <section className="panel min-w-0">
      <div className="bar">
        <h3>
          <Activity />
          {more ? "Live operations" : "Execution history"}{" "}
          <code>{ops.length}</code>
        </h3>
        {more && (
          <button className="link" onClick={more}>
            Timeline <ArrowRight />
          </button>
        )}
      </div>
      {!more && (
        <div className="flex gap-2 flex-wrap p-4">
          {Object.entries(fields).map(([k, f]) => (
            <select
              key={k}
              aria-label={k}
              value={filter[k] || ""}
              onChange={(e) => set({ ...filter, [k]: e.target.value })}
            >
              <option value="">{k} · All</option>
              {[...new Set(ops.flatMap(f))].filter(Boolean).map((v) => (
                <option key={v}>{v}</option>
              ))}
            </select>
          ))}
        </div>
      )}
      {!rows.length && (
        <div className="empty">
          {ops.length
            ? "No operations match these filters."
            : "Start or step a simulation to inspect its operations."}
        </div>
      )}
      {rows.map((o) => (
        <div key={o.sequence}>
          <button
            className="entry"
            onClick={() => open(expanded === o.sequence ? 0 : o.sequence)}
          >
            <code>#{o.sequence}</code>
            <code>{ms(o.time)}</code>
            {badge(o)}
            <span>{o.message.event}</span>
            <span>{o.consumer || o.message.producer}</span>
            {!more && (
              <code>
                P{o.message.partition} · {o.message.offset} · try {o.attempt}
              </code>
            )}
            {o.violations.length > 0 ? (
              <TriangleAlert className="danger" />
            ) : (
              <ChevronRight />
            )}
          </button>
          {expanded === o.sequence && (
            <div className="p-4">
              {o.violations.map((v) => (
                <p key={v.expected} className="danger">
                  {v.entity} · {v.expected} · {v.observed}
                </p>
              ))}
              {o.failure && <p className="danger">{o.failure}</p>}Event payload{" "}
              {json(o.message)}
              <div className="pair">
                <div>Before{json(ops[o.sequence - 2]?.state || { stock })}</div>
                <div>After{json(o.state)}</div>
              </div>
              <details>
                <summary>Broker state</summary>
                {json({
                  offsets: o.offsets,
                  depths: o.depths,
                  offlineUntil: o.offlineUntil,
                })}
              </details>
            </div>
          )}
        </div>
      ))}
    </section>
  );
}
export function Comparison({
  ops,
  result,
  verify,
}: {
  ops: Op[];
  result?: Replay;
  verify: () => void;
}) {
  const [i, move] = useState(0);
  const end = Math.max(0, ops.length - 1, (result?.actual.length || 0) - 1);
  const expected = ops[i],
    actual = result?.actual[i];
  return (
    <section className="panel">
      <div className="bar">
        <h3>Recorded vs. re-executed</h3>
        <button className="primary" onClick={verify} disabled={!ops.length}>
          <RotateCcw />
          Verify replay
        </button>
      </div>
      <div className="p-5">
        {result ? (
          result.mismatch ? (
            <button
              className="danger"
              onClick={() => move(result.mismatch! - 1)}
            >
              First divergence at #{result.mismatch} · inspect
            </button>
          ) : (
            <p className="mint">
              Matched all {result.actual.length} recorded operations
            </p>
          )
        ) : (
          <p>Verify to run the original scenario again from its seed.</p>
        )}
        {ops.length > 0 && (
          <>
            <div className="flex items-center gap-3 my-5">
              <button disabled={!i} onClick={() => move(i - 1)}>
                <ChevronLeft />
              </button>
              <input
                className="flex-1"
                aria-label="Replay position"
                type="range"
                max={end}
                value={i}
                onChange={(e) => move(+e.target.value)}
              />
              <button disabled={i === end} onClick={() => move(i + 1)}>
                <ChevronRight />
              </button>
              <code>
                #{i + 1} / {end + 1}
              </code>
            </div>
            <div className="pair">
              {[expected, actual].map((o, j) => (
                <div key={j}>
                  <h3>
                    {j ? "Actual" : "Expected"} · {o?.type}
                  </h3>
                  {o
                    ? Object.entries(o).map(([key, value]) => (
                        <div
                          className={
                            result?.mismatch === i + 1 &&
                            JSON.stringify(expected?.[key as keyof Op]) !==
                              JSON.stringify(actual?.[key as keyof Op])
                              ? "diff"
                              : ""
                          }
                          key={key}
                        >
                          {key}
                          {json(value)}
                        </div>
                      ))
                    : "No operation"}
                </div>
              ))}
            </div>
          </>
        )}
      </div>
    </section>
  );
}
