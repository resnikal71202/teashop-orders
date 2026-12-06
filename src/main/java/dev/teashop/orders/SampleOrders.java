package dev.teashop.orders;

import dev.teashop.orders.v2.Money;
import dev.teashop.orders.v2.Order;
import dev.teashop.orders.v2.OrderEvent;
import dev.teashop.orders.v2.OrderLine;
import dev.teashop.orders.v2.OrderStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Deterministic demo data (v2): the same seed always gives the same orders. */
public final class SampleOrders {
  /** The shop only sells in euro; v1 cannot carry another currency. */
  public static final String CURRENCY = "EUR";

  private record Tea(String sku, String name, long priceMinor) {}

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
      line.setUnitPrice(money(tea.priceMinor()));
      lines.add(line);
    }
    Order order = new Order();
    order.setOrderId(orderId);
    order.setCustomerId("cust-" + (1000 + random.nextInt(9000)));
    order.setLines(lines);
    order.setTotal(money(totalMinor(lines)));
    order.setStatus(OrderStatus.PLACED);
    order.setPlacedAt(placedAt);
    return order;
  }

  public static Money money(long amountMinor) {
    Money money = new Money();
    money.setAmountMinor(amountMinor);
    money.setCurrency(CURRENCY);
    return money;
  }

  public static long totalMinor(List<OrderLine> lines) {
    return lines.stream().mapToLong(l -> l.getQuantity() * l.getUnitPrice().getAmountMinor()).sum();
  }

  /** An event carrying the full order state after a change from {@code previous}. */
  public static OrderEvent event(
      String eventId, Instant occurredAt, Order order, OrderStatus previous) {
    OrderEvent event = new OrderEvent();
    event.setEventId(eventId);
    event.setOccurredAt(occurredAt);
    event.setOrder(order);
    event.setPreviousStatus(previous);
    return event;
  }
}
