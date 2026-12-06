// Reads the Java fixtures with the teashop-orders npm package and writes them back.
//
//   tsx xlang.ts <fixtures-dir> <out-dir>
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import * as v1 from "teashop-orders/v1";
import * as v2 from "teashop-orders/v2";

const PLACED_AT = Date.parse("2026-01-15T09:30:00.123Z");
const OCCURRED_AT = Date.parse("2026-01-15T09:30:01Z");

function check(ok: boolean, what: unknown): asserts ok {
  if (!ok) throw new Error(`xlang check failed: ${JSON.stringify(what, (_, v) => (typeof v === "bigint" ? `${v}n` : v))}`);
}

const reader = (dir: string) => (name: string) => new Uint8Array(readFileSync(`${dir}/${name}.bin`));

function write(dir: string, values: Record<string, Uint8Array>) {
  mkdirSync(dir, { recursive: true });
  for (const [name, bytes] of Object.entries(values)) writeFileSync(`${dir}/${name}.bin`, bytes);
}

function checkV1Order(order: v1.Order) {
  check(order.orderId === "ord-fixture-1", order.orderId);
  check(order.status === v1.OrderStatus.PLACED, order.status);
  check(order.lines.length > 0, "no lines");
  const sum = order.lines.reduce((acc, l) => acc + l.quantity * Number(l.unitPriceCents), 0);
  check(Number(order.totalCents) === sum, `total ${order.totalCents} != ${sum}`);
  check(order.placedAt.getTime() === PLACED_AT, order.placedAt);
}

function runV1(src: string, dst: string) {
  const read = reader(src);
  const event = v1.deserializeOrderEvent(read("OrderEvent"));
  check(event.eventId === "evt-fixture-1", event.eventId);
  check(event.occurredAt.getTime() === OCCURRED_AT, event.occurredAt);
  check(event.order != null, "event without order");
  checkV1Order(event.order);

  const order = v1.deserializeOrder(read("Order"));
  checkV1Order(order);
  const line = v1.deserializeOrderLine(read("OrderLine"));
  check(line.sku === order.lines[0].sku, line);

  write(dst, {
    OrderEvent: v1.serializeOrderEvent(event),
    Order: v1.serializeOrder(order),
    OrderLine: v1.serializeOrderLine(line),
  });
  console.log(`ts v1: ${order.lines.length} lines, total ${order.totalCents}`);
}

function checkV2Order(order: v2.Order) {
  check(order.orderId === "ord-fixture-1", order.orderId);
  check(order.status === v2.OrderStatus.PAID, order.status);
  check(order.lines.length > 0, "no lines");
  check(order.total?.currency === "EUR", order.total);
  let sum = 0;
  for (const l of order.lines) {
    check(l.unitPrice?.currency === "EUR", l);
    sum += l.quantity * Number(l.unitPrice.amountMinor);
  }
  check(Number(order.total.amountMinor) === sum, `total ${order.total.amountMinor} != ${sum}`);
  check(order.placedAt.getTime() === PLACED_AT, order.placedAt);
}

function runV2(src: string, dst: string) {
  const read = reader(src);
  const event = v2.deserializeOrderEvent(read("OrderEvent"));
  check(event.eventId === "evt-fixture-2", event.eventId);
  check(event.occurredAt.getTime() === OCCURRED_AT, event.occurredAt);
  check(event.previousStatus === v2.OrderStatus.PLACED, event.previousStatus);
  check(event.order != null, "event without order");
  checkV2Order(event.order);

  const order = v2.deserializeOrder(read("Order"));
  checkV2Order(order);
  const line = v2.deserializeOrderLine(read("OrderLine"));
  check(line.sku === order.lines[0].sku, line);
  const money = v2.deserializeMoney(read("Money"));
  check(money.currency === "EUR" && Number(money.amountMinor) === Number(order.total?.amountMinor), money);

  write(dst, {
    OrderEvent: v2.serializeOrderEvent(event),
    Order: v2.serializeOrder(order),
    OrderLine: v2.serializeOrderLine(line),
    Money: v2.serializeMoney(money),
  });
  console.log(`ts v2: ${order.lines.length} lines, total ${money.amountMinor} ${money.currency}`);
}

const [fixtures, out] = process.argv.slice(2);
runV1(`${fixtures}/v1`, `${out}/v1`);
runV2(`${fixtures}/v2`, `${out}/v2`);
console.log(`ts: wrote ${out}`);
