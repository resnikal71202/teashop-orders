package dev.teashop.orders;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.teashop.orders.fixtures.WriteFixtures;
import dev.teashop.orders.v1.Order;
import dev.teashop.orders.v1.OrderEvent;
import dev.teashop.orders.v1.OrderStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class OrderEventSerializationTest {
  private static OrderEvent sample() {
    Order order = new SampleOrders(7).nextOrder("ord-1", Instant.parse("2026-03-01T10:00:00Z"));
    return SampleOrders.event("evt-1", Instant.parse("2026-03-01T10:00:01Z"), order);
  }

  @Test
  void roundTripKeepsAllFields() {
    OrderEvent event = sample();
    OrderEvent back = OrderEvent.fromBytes(event.toBytes());

    assertEquals(event, back);
    assertEquals("ord-1", back.getOrder().getOrderId());
    assertEquals(OrderStatus.PLACED, back.getOrder().getStatus());
    assertEquals(Instant.parse("2026-03-01T10:00:01Z"), back.getOccurredAt());
  }

  @Test
  void totalIsSumOfLines() {
    Order order = sample().getOrder();
    assertTrue(order.getTotalCents() > 0);
    assertEquals(SampleOrders.totalCents(order.getLines()), order.getTotalCents());
  }

  @Test
  void negativeCentsSurvive() {
    // sint64 maps to a signed Fory type (proto int64 would be unsigned, see orders.proto).
    Order order = sample().getOrder();
    order.setTotalCents(-500);
    assertEquals(-500, Order.fromBytes(order.toBytes()).getTotalCents());
  }

  @Test
  void fixturesAreDeterministic() {
    var a = WriteFixtures.v1();
    var b = WriteFixtures.v1();
    assertEquals(a.keySet(), b.keySet());
    a.forEach((name, bytes) -> assertArrayEquals(bytes, b.get(name), name));
  }
}
