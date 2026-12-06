package dev.teashop.orders;

import dev.teashop.orders.v1.Order;
import dev.teashop.orders.v1.OrderEvent;
import dev.teashop.orders.v1.OrderLine;
import dev.teashop.orders.v1.OrderStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Deterministic demo data: the same seed always gives the same orders. */
public final class SampleOrders {
  private record Tea(String sku, String name, long priceCents) {}

  private static final List<Tea> CATALOG =
      List.of(
          new Tea("SENCHA-100G", "Sencha Kagoshima", 1290),
          new Tea("ASSAM-250G", "Assam Halmari", 1150),
          new Tea("DARJ-100G", "Darjeeling First Flush", 1890),
          new Tea("ROOIBOS-250G", "Rooibos Vanilla", 790),
          new Tea("GENMAI-100G", "Genmaicha", 990));

  private final Random random;

  public SampleOrders(long seed) {
    this.random = new Random(seed);
  }

  /** A new order in state PLACED with 1–3 lines. */
  public Order nextOrder(String orderId, Instant placedAt) {
    List<OrderLine> lines = new ArrayList<>();
    int count = 1 + random.nextInt(3);
    for (int i = 0; i < count; i++) {
      Tea tea = CATALOG.get(random.nextInt(CATALOG.size()));
      OrderLine line = new OrderLine();
      line.setSku(tea.sku());
      line.setName(tea.name());
      line.setQuantity(1 + random.nextInt(4));
      line.setUnitPriceCents(tea.priceCents());
      lines.add(line);
    }
    Order order = new Order();
    order.setOrderId(orderId);
    order.setCustomerId("cust-" + (1000 + random.nextInt(9000)));
    order.setLines(lines);
    order.setTotalCents(totalCents(lines));
    order.setStatus(OrderStatus.PLACED);
    order.setPlacedAt(placedAt);
    return order;
  }

  public static long totalCents(List<OrderLine> lines) {
    return lines.stream().mapToLong(l -> l.getQuantity() * l.getUnitPriceCents()).sum();
  }

  /** An event carrying the full order state after a change. */
  public static OrderEvent event(String eventId, Instant occurredAt, Order order) {
    OrderEvent event = new OrderEvent();
    event.setEventId(eventId);
    event.setOccurredAt(occurredAt);
    event.setOrder(order);
    return event;
  }
}
