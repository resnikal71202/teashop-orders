package dev.teashop.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.teashop.orders.v2.Order;
import dev.teashop.orders.v2.OrderStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class V1MappingTest {
  private static final Instant AT = Instant.parse("2026-03-01T10:00:00Z");

  private static Order order(OrderStatus status) {
    Order order = new SampleOrders(3).nextOrder("ord-m", AT);
    order.setStatus(status);
    return order;
  }

  @Test
  void statuses() {
    assertEquals(dev.teashop.orders.v1.OrderStatus.PAID, V1Mapping.status(OrderStatus.PACKED));
    assertEquals(
        dev.teashop.orders.v1.OrderStatus.SHIPPED, V1Mapping.status(OrderStatus.DELIVERED));
    assertEquals(
        dev.teashop.orders.v1.OrderStatus.CANCELLED, V1Mapping.status(OrderStatus.CANCELLED));
  }

  @Test
  void orderFields() {
    Order v2 = order(OrderStatus.PACKED);
    var v1 = V1Mapping.order(v2);
    assertEquals(v2.getOrderId(), v1.getOrderId());
    assertEquals(v2.getCustomerId(), v1.getCustomerId());
    assertEquals(v2.getTotal().getAmountMinor(), v1.getTotalCents());
    assertEquals(v2.getLines().size(), v1.getLines().size());
    assertEquals(
        v2.getLines().getFirst().getUnitPrice().getAmountMinor(),
        v1.getLines().getFirst().getUnitPriceCents());
    assertEquals(dev.teashop.orders.v1.OrderStatus.PAID, v1.getStatus());
    assertEquals(AT, v1.getPlacedAt());
  }

  @Test
  void eventOnlyWhenV1StatusChanges() {
    assertTrue(
        V1Mapping.event(
                SampleOrders.event("e1", AT, order(OrderStatus.PLACED), OrderStatus.UNSPECIFIED))
            .isPresent());
    assertTrue(
        V1Mapping.event(SampleOrders.event("e2", AT, order(OrderStatus.PAID), OrderStatus.PLACED))
            .isPresent());
    assertTrue(
        V1Mapping.event(SampleOrders.event("e3", AT, order(OrderStatus.PACKED), OrderStatus.PAID))
            .isEmpty());
    var shipped =
        V1Mapping.event(
            SampleOrders.event("e4", AT, order(OrderStatus.SHIPPED), OrderStatus.PACKED));
    assertEquals("e4", shipped.orElseThrow().getEventId());
    assertTrue(
        V1Mapping.event(
                SampleOrders.event("e5", AT, order(OrderStatus.DELIVERED), OrderStatus.SHIPPED))
            .isEmpty());
  }

  @Test
  void rejectsOtherCurrencies() {
    Order order = order(OrderStatus.PLACED);
    order.getTotal().setCurrency("USD");
    assertThrows(IllegalArgumentException.class, () -> V1Mapping.order(order));
  }
}
