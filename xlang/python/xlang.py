"""Reads the Java fixtures with the teashop-orders wheel and writes them back.

python xlang.py <fixtures-dir> <out-dir>
"""

from __future__ import annotations

import datetime
import sys
from pathlib import Path

from teashop_orders import v1

PLACED_AT = datetime.datetime(2026, 1, 15, 9, 30, 0, 123000, tzinfo=datetime.UTC)
OCCURRED_AT = datetime.datetime(2026, 1, 15, 9, 30, 1, tzinfo=datetime.UTC)


def check(ok: bool, what: object) -> None:
    """Like assert, but not stripped by python -O."""
    if not ok:
        raise SystemExit(f"xlang check failed: {what}")


def check_order(order: v1.Order) -> None:
    check(order.order_id == "ord-fixture-1", order.order_id)
    check(order.status == v1.OrderStatus.PLACED, order.status)
    check(bool(order.lines), "no lines")
    total = sum(line.quantity * line.unit_price_cents for line in order.lines)
    check(order.total_cents == total, f"total {order.total_cents} != {total}")
    check(order.placed_at == PLACED_AT, order.placed_at)


def main(fixtures: Path, out: Path) -> None:
    src, dst = fixtures / "v1", out / "v1"
    dst.mkdir(parents=True, exist_ok=True)

    event = v1.OrderEvent.from_bytes((src / "OrderEvent.bin").read_bytes())
    check(event.event_id == "evt-fixture-1", event.event_id)
    check(event.occurred_at == OCCURRED_AT, event.occurred_at)
    if event.order is None:
        raise SystemExit("xlang check failed: event without order")
    check_order(event.order)

    order = v1.Order.from_bytes((src / "Order.bin").read_bytes())
    check_order(order)
    check(order == event.order, "Order.bin differs from the order in OrderEvent.bin")

    line = v1.OrderLine.from_bytes((src / "OrderLine.bin").read_bytes())
    check(line == order.lines[0], line)

    for name, value in (("OrderEvent", event), ("Order", order), ("OrderLine", line)):
        (dst / f"{name}.bin").write_bytes(value.to_bytes())
    print(f"python: {len(order.lines)} lines, total {order.total_cents}; wrote {dst}")


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]))
