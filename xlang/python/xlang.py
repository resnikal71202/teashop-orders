"""Reads the Java fixtures with the teashop-orders wheel and writes them back.

python xlang.py <fixtures-dir> <out-dir>
"""

from __future__ import annotations

import datetime
import sys
from pathlib import Path

from teashop_orders import v1, v2

PLACED_AT = datetime.datetime(2026, 1, 15, 9, 30, 0, 123000, tzinfo=datetime.UTC)
OCCURRED_AT = datetime.datetime(2026, 1, 15, 9, 30, 1, tzinfo=datetime.UTC)


def check(ok: bool, what: object) -> None:
    """Like assert, but not stripped by python -O."""
    if not ok:
        raise SystemExit(f"xlang check failed: {what}")


def write(dst: Path, values: dict[str, bytes]) -> None:
    dst.mkdir(parents=True, exist_ok=True)
    for name, data in values.items():
        (dst / f"{name}.bin").write_bytes(data)


def check_v1_order(order: v1.Order) -> None:
    check(order.order_id == "ord-fixture-1", order.order_id)
    check(order.status == v1.OrderStatus.PLACED, order.status)
    check(bool(order.lines), "no lines")
    total = sum(line.quantity * line.unit_price_cents for line in order.lines)
    check(order.total_cents == total, f"total {order.total_cents} != {total}")
    check(order.placed_at == PLACED_AT, order.placed_at)


def run_v1(src: Path, dst: Path) -> None:
    event = v1.OrderEvent.from_bytes((src / "OrderEvent.bin").read_bytes())
    check(event.event_id == "evt-fixture-1", event.event_id)
    check(event.occurred_at == OCCURRED_AT, event.occurred_at)
    if event.order is None:
        raise SystemExit("xlang check failed: event without order")
    check_v1_order(event.order)

    order = v1.Order.from_bytes((src / "Order.bin").read_bytes())
    check_v1_order(order)
    check(order == event.order, "Order.bin differs from the order in OrderEvent.bin")

    line = v1.OrderLine.from_bytes((src / "OrderLine.bin").read_bytes())
    check(line == order.lines[0], line)

    write(
        dst,
        {
            "OrderEvent": event.to_bytes(),
            "Order": order.to_bytes(),
            "OrderLine": line.to_bytes(),
        },
    )
    print(f"python v1: {len(order.lines)} lines, total {order.total_cents}")


def check_v2_order(order: v2.Order) -> None:
    check(order.order_id == "ord-fixture-1", order.order_id)
    check(order.status == v2.OrderStatus.PAID, order.status)
    check(bool(order.lines), "no lines")
    check(order.total is not None and order.total.currency == "EUR", order.total)
    for line in order.lines:
        check(line.unit_price is not None and line.unit_price.currency == "EUR", line)
    total = sum(line.quantity * line.unit_price.amount_minor for line in order.lines)
    check(
        order.total.amount_minor == total,
        f"total {order.total.amount_minor} != {total}",
    )
    check(order.placed_at == PLACED_AT, order.placed_at)


def run_v2(src: Path, dst: Path) -> None:
    event = v2.OrderEvent.from_bytes((src / "OrderEvent.bin").read_bytes())
    check(event.event_id == "evt-fixture-2", event.event_id)
    check(event.occurred_at == OCCURRED_AT, event.occurred_at)
    check(event.previous_status == v2.OrderStatus.PLACED, event.previous_status)
    if event.order is None:
        raise SystemExit("xlang check failed: event without order")
    check_v2_order(event.order)

    order = v2.Order.from_bytes((src / "Order.bin").read_bytes())
    check_v2_order(order)
    check(order == event.order, "Order.bin differs from the order in OrderEvent.bin")

    line = v2.OrderLine.from_bytes((src / "OrderLine.bin").read_bytes())
    check(line == order.lines[0], line)
    money = v2.Money.from_bytes((src / "Money.bin").read_bytes())
    check(money == order.total, money)

    write(
        dst,
        {
            "OrderEvent": event.to_bytes(),
            "Order": order.to_bytes(),
            "OrderLine": line.to_bytes(),
            "Money": money.to_bytes(),
        },
    )
    total = f"{money.amount_minor} {money.currency}"
    print(f"python v2: {len(order.lines)} lines, total {total}")


def main(fixtures: Path, out: Path) -> None:
    run_v1(fixtures / "v1", out / "v1")
    run_v2(fixtures / "v2", out / "v2")
    print(f"python: wrote {out}")


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]))
