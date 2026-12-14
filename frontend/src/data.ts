export type Consumer = {
  name: string;
  group: string;
  events: string[];
  processingMs: number;
};
export type Rule = {
  consumer: string;
  event: string;
  fault: string;
  order: number;
  attempt: number;
  delay: number;
};
export type Scenario = {
  name: string;
  description: string;
  orders: number;
  stock: number;
  amount: number;
  idempotent: boolean;
  decline: boolean;
  policy: {
    partitions: number;
    retries: number;
    backoffMs: number;
    jitterMs: number;
    seed: number;
    consumers: Consumer[];
    rules: Rule[];
  };
};
export type Summary = {
  id: string;
  created: string;
  scenario: Scenario;
  complete: boolean;
  steps: number;
  duration: number;
  processed: number;
  retries: number;
  failures: number;
  violations: number;
};
type State = Record<string, number>;
export type Op = {
  sequence: number;
  time: number;
  type: string;
  consumer: string;
  group: string;
  attempt: number;
  failure: string;
  state: State;
  depths: State;
  offsets: State;
  offlineUntil: State;
  violations: { expected: string; observed: string; entity: string }[];
  message: {
    id: number;
    producer: string;
    order: number;
    event: string;
    topic: string;
    amount: number;
    offset: number;
    partition: number;
  };
};
export type View = { summary: Summary; running: boolean; operations: Op[] };
export type Replay = {
  actual: Op[];
  mismatch: number | null;
  expected: Op | null;
  observed: Op | null;
};
export async function api<T>(path: string, body?: unknown): Promise<T> {
  const res = await fetch(
    "/api/" + path,
    body === undefined
      ? {}
      : {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        },
  );
  if (!res.ok)
    throw Error(
      (await res.json().catch(() => ({})))?.detail ||
        "Request failed (" + res.status + "). Check the local server.",
    );
  return res.json();
}
export const ms = (n: number) => new Date(n).toISOString().slice(11, 23);
export const sum = (values: number[]) => values.reduce((a, b) => a + b, 0);
