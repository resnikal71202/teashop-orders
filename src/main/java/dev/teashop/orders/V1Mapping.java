package dev.teashop.orders;

import dev.teashop.orders.v2.Order;
import dev.teashop.orders.v2.OrderEvent;
import dev.teashop.orders.v2.OrderLine;
import dev.teashop.orders.v2.OrderStatus;
import java.util.List;
import java.util.Optional;

/**
 * v2 → v1 during dual publish (PLAN.md §6: v2 is the source, v1 is mapped from it).
 *
 * <p>v1 has no PACKED and DELIVERED; they map to PAID and SHIPPED. A v2 change that does not change
 * the v1 status (PAID → PACKED, SHIPPED → DELIVERED) produces no v1 event, so v1 consumers see the
 * same lifecycle as before 1.1.0. The v1 event keeps the v2 event id.
 */
public final class V1Mapping {
  public static dev.teashop.orders.v1.OrderStatus status(OrderStatus status) {
    return switch (status) {
      case UNSPECIFIED -> dev.teashop.orders.v1.OrderStatus.UNSPECIFIED;
      case PLACED -> dev.teashop.orders.v1.OrderStatus.PLACED;
      case PAID, PACKED -> dev.teashop.orders.v1.OrderStatus.PAID;
      case SHIPPED, DELIVERED -> dev.teashop.orders.v1.OrderStatus.SHIPPED;
      case CANCELLED -> dev.teashop.orders.v1.OrderStatus.CANCELLED;
    };
  }

  /** The order as v1 sees it. v1 amounts are euro cents, so other currencies are rejected. */
  public static dev.teashop.orders.v1.Order order(Order order) {
    requireEuro(order.getTotal().getCurrency(), order.getOrderId());
    List<dev.teashop.orders.v1.OrderLine> lines =
        order.getLines().stream().map(l -> line(l, order.getOrderId())).toList();
    var v1 = new dev.teashop.orders.v1.Order();
    v1.setOrderId(order.getOrderId());
    v1.setCustomerId(order.getCustomerId());
    v1.setLines(lines);
    v1.setTotalCents(order.getTotal().getAmountMinor());
    v1.setStatus(status(order.getStatus()));
    v1.setPlacedAt(order.getPlacedAt());
    return v1;
  }

  /** The v1 event for a v2 event, or empty if the v1 status did not change. */
  public static Optional<dev.teashop.orders.v1.OrderEvent> event(OrderEvent event) {
    OrderStatus previous = event.getPreviousStatus();
    OrderStatus current = event.getOrder().getStatus();
    if (previous != OrderStatus.UNSPECIFIED && status(previous) == status(current)) {
      return Optional.empty();
    }
    var v1 = new dev.teashop.orders.v1.OrderEvent();
    v1.setEventId(event.getEventId());
    v1.setOccurredAt(event.getOccurredAt());
    v1.setOrder(order(event.getOrder()));
    return Optional.of(v1);
  }

  private static dev.teashop.orders.v1.OrderLine line(OrderLine line, String orderId) {
    requireEuro(line.getUnitPrice().getCurrency(), orderId);
    var v1 = new dev.teashop.orders.v1.OrderLine();
    v1.setSku(line.getSku());
    v1.setName(line.getName());
    v1.setQuantity(line.getQuantity());
    v1.setUnitPriceCents(line.getUnitPrice().getAmountMinor());
    return v1;
  }

  private static void requireEuro(String currency, String orderId) {
    if (!SampleOrders.CURRENCY.equals(currency)) {
      throw new IllegalArgumentException(
          "order " + orderId + ": v1 only carries euro cents, got " + currency);
    }
  }

  private V1Mapping() {}
}
