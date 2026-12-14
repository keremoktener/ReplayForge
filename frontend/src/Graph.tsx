import { useMemo, useState, useEffect } from "react";
import {
  BaseEdge,
  type EdgeProps,
  ReactFlow,
  Background,
  Controls,
  Handle,
  Position,
  MarkerType,
  useNodesState,
  type Node,
} from "@xyflow/react";
import {
  ShoppingBag,
  CreditCard,
  Boxes,
  Truck,
  Bell,
  Workflow,
} from "lucide-react";
import { type Op, type Scenario, sum } from "./data";
const icons = [ShoppingBag, CreditCard, Boxes, Truck, Bell];
const colors = ["#62adff", "#ad91ff", "#ffbf66", "#48d6c0", "#f085bf"];
const coords = [
  [0, 92],
  [332, 0],
  [705, 0],
  [332, 186],
  [705, 186],
];
const names = ["Order", "Payment", "Inventory", "Shipping", "Notification"];
const producers: Record<string, string> = {
  OrderCreated: "Order",
  PaymentCompleted: "Payment",
  InventoryReserved: "Inventory",
  InventoryRejected: "Inventory",
  PaymentFailed: "Payment",
  OrderConfirmed: "Order",
  OrderCancelled: "Order",
  ShipmentCreated: "Shipping",
  RefundIssued: "Payment",
};
export function SymbolIcon({ name }: { name: string }) {
  const i = names.indexOf(name),
    Icon = icons[i] || Workflow;
  return (
    <span
      className="symbol"
      style={{ color: colors[i], background: colors[i] + "1a" }}
    >
      <Icon size={19} />
    </span>
  );
}
type Data = {
  name: string;
  status: string;
  processed: number;
  active: boolean;
};
function Service({ data: d }: { data: Data }) {
  return (
    <div className={"service " + (d.active ? "active" : "")}>
      <Handle type="target" position={Position.Left} />
      <Handle type="target" id="base" position={Position.Top} />
      <div className="flex items-center gap-3">
        <SymbolIcon name={d.name} />
        <strong>{d.name} Service</strong>
      </div>
      <div className="flex justify-between items-center mt-3 small">
        <span>
          <i className={d.status === "Offline" ? "red" : ""} />
          {d.status}
        </span>
        <code>{d.processed} processed</code>
      </div>
      <Handle type="source" position={Position.Right} />
      <Handle type="source" id="back" position={Position.Top} />
    </div>
  );
}
function ReturnEdge(props: EdgeProps) {
  const { sourceX: x, sourceY: y, targetX: u, targetY: v } = props;
  const top = Math.min(y, v) - 24;
  return (
    <BaseEdge
      style={props.style}
      markerEnd={props.markerEnd}
      label={props.label}
      labelStyle={props.labelStyle}
      labelBgStyle={props.labelBgStyle}
      path={`M ${x} ${y} V ${top + 10} Q ${x} ${top} ${x - 10} ${top} H ${u + 10} Q ${u} ${top} ${u} ${top + 10} V ${v}`}
      labelX={(x + u) / 2}
      labelY={top}
    />
  );
}
const edgeTypes = { back: ReturnEdge };
const nodeTypes = { service: Service };
const noOps: Op[] = [];
export function Graph({
  scenario,
  ops = noOps,
  running = false,
  onSelect,
}: {
  scenario: Scenario;
  ops?: Op[];
  running?: boolean;
  onSelect?: (s: string) => void;
}) {
  const [selected, set] = useState("");
  const last = ops.at(-1);
  const services = scenario.policy.consumers;
  const initial = useMemo(
    () =>
      services.map((c) => {
        const [x, y] = coords[names.indexOf(c.name)];
        const active =
          running && (last?.consumer || last?.message.producer) === c.name;
        const status =
          last?.offlineUntil[c.name] != null
            ? "Offline"
            : active
              ? "Active"
              : "Ready";
        return {
          id: c.name,
          position: { x, y },
          type: "service",
          data: {
            name: c.name,
            active: active || selected === c.name,
            status,
            processed: ops.filter(
              (o) => o.consumer === c.name && o.type === "PROCESS",
            ).length,
          },
        };
      }),
    [services, ops, running, selected, last],
  );
  const [nodes, update, change] = useNodesState<Node>(initial);
  useEffect(
    () =>
      update((old) =>
        initial.map((n) => ({
          ...n,
          position: old.find((x) => x.id === n.id)?.position || n.position,
        })),
      ),
    [initial, update],
  );
  const edges = services.flatMap((c) =>
    c.events.flatMap((event) => {
      const source = producers[event],
        target = c.name;
      const hot =
        running &&
        last?.message.event === event &&
        (!last.consumer || last.consumer === target);
      if (
        !hot &&
        ![
          "OrderCreated",
          "PaymentCompleted",
          "InventoryReserved",
          "OrderConfirmed",
          "ShipmentCreated",
        ].includes(event)
      )
        return [];
      const back = target === "Order";
      const color = hot ? "#55e5ba" : "#536888";
      return [
        {
          id: event + target,
          source,
          target,
          sourceHandle: back ? "back" : null,
          targetHandle: back ? "base" : null,
          type: back ? "back" : "default",
          animated: hot,
          label: event,
          labelStyle: {
            fill: hot ? color : "#abc0dd",
            fontSize: 11,
            fontFamily: "JetBrains Mono Variable",
          },
          labelBgStyle: { fill: "#0d121c" },
          labelBgPadding: [5, 4] as [number, number],
          style: { stroke: color, strokeWidth: hot ? 3 : 1.5 },
          markerEnd: {
            type: MarkerType.ArrowClosed,
            color,
            width: 16,
            height: 16,
          },
        },
      ];
    }),
  );
  const current = services.find((c) => c.name === selected);
  return (
    <section className="panel">
      <div className="bar">
        <h3>
          <Workflow />
          Service topology
        </h3>
        <span className="small">
          {services.length} services　·　{scenario.policy.partitions} partitions
          per topic
        </span>
      </div>
      <div className="graph">
        <ReactFlow
          nodes={nodes}
          nodeTypes={nodeTypes}
          edgeTypes={edgeTypes}
          onNodesChange={change}
          edges={edges}
          fitView
          fitViewOptions={{ padding: 0.46, maxZoom: 1.16 }}
          nodesConnectable={false}
          onNodeClick={(_, n) => {
            set(n.id);
            onSelect?.(n.id);
          }}
          onPaneClick={() => set("")}
          minZoom={0.2}
        >
          <Background gap={20} color="#314055" />
          <Controls showInteractive={false} />
        </ReactFlow>
      </div>
      {current && (
        <div className="bar small">
          <span>
            {current.group} · {current.processingMs} ms ·{" "}
            {current.events.join(", ") || "Unsubscribed"}
          </span>
          <button onClick={() => set("")}>Close</button>
        </div>
      )}
    </section>
  );
}
export function Consumers({
  scenario,
  last,
}: {
  scenario: Scenario;
  last?: Op;
}) {
  const keys = Object.keys(last?.depths || {}).sort();
  return (
    <section className="panel">
      <div className="bar">
        <h3>
          <Boxes />
          Consumer groups
        </h3>
        <span className="small">
          {sum(Object.values(last?.depths || {}))} queued
        </span>
      </div>
      <table>
        <thead>
          <tr>
            <th>Consumer</th>
            <th>Group</th>
            <th>Queue</th>
            <th>Offsets</th>
          </tr>
        </thead>
        <tbody>
          {scenario.policy.consumers.map((c) => {
            const lanes = keys.filter((k) => k.startsWith(c.group + "/"));
            return (
              <tr key={c.name}>
                <td>
                  <i
                    className={last?.offlineUntil[c.name] != null ? "red" : ""}
                  />
                  {c.name}
                </td>
                <td>{c.group}</td>
                <td>{sum(lanes.map((k) => last!.depths[k]))}</td>
                <td>
                  {lanes.length ? (
                    <details>
                      <summary>{lanes.length} lanes</summary>
                      {lanes.map((k) => (
                        <div key={k}>
                          {k.slice(c.group.length + 1)} →{" "}
                          {last!.offsets[k] ?? "—"}
                        </div>
                      ))}
                    </details>
                  ) : (
                    "—"
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}
