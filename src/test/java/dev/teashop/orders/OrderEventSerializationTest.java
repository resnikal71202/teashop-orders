package dev.teashop.orders;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.teashop.orders.fixtures.WriteFixtures;
import dev.teashop.orders.v2.Order;
import dev.teashop.orders.v2.OrderEvent;
import dev.teashop.orders.v2.OrderStatus;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OrderEventSerializationTest {
  private static OrderEvent sample() {
    Order order = new SampleOrders(7).nextOrder("ord-1", Instant.parse("2026-03-01T10:00:00Z"));
    return SampleOrders.event(
        "evt-1", Instant.parse("2026-03-01T10:00:01Z"), order, OrderStatus.UNSPECIFIED);
  }

  @Test
  void roundTripKeepsAllFields() {
    OrderEvent event = sample();
    OrderEvent back = OrderEvent.fromBytes(event.toBytes());

    assertEquals(event, back);
    assertEquals("ord-1", back.getOrder().getOrderId());
    assertEquals(OrderStatus.PLACED, back.getOrder().getStatus());
    assertEquals(OrderStatus.UNSPECIFIED, back.getPreviousStatus());
    assertEquals("EUR", back.getOrder().getTotal().getCurrency());
    assertEquals(Instant.parse("2026-03-01T10:00:01Z"), back.getOccurredAt());
  }

  @Test
  void totalIsSumOfLines() {
    Order order = sample().getOrder();
    assertTrue(order.getTotal().getAmountMinor() > 0);
    assertEquals(SampleOrders.totalMinor(order.getLines()), order.getTotal().getAmountMinor());
  }

  @Test
  void negativeAmountsSurvive() {
    // sint64 maps to a signed Fory type (proto int64 would be unsigned).
    Order order = sample().getOrder();
    order.setTotal(SampleOrders.money(-500));
    assertEquals(-500, Order.fromBytes(order.toBytes()).getTotal().getAmountMinor());
  }

  @Test
  void fixturesAreDeterministic() {
    for (var make :
        java.util.List.<java.util.function.Supplier<Map<String, byte[]>>>of(
            WriteFixtures::v1, WriteFixtures::v2)) {
      var a = make.get();
      var b = make.get();
      assertEquals(a.keySet(), b.keySet());
      a.forEach((name, bytes) -> assertArrayEquals(bytes, b.get(name), name));
    }
  }

  /** v1 is now mapped from v2; v1 consumers must get exactly the bytes of release 1.0.x. */
  @Test
  void v1FixturesMatchRelease10() throws IOException {
    for (var e : WriteFixtures.v1().entrySet()) {
      String resource = "/fixtures-1.0/v1/" + e.getKey() + ".bin";
      try (InputStream in = getClass().getResourceAsStream(resource)) {
        assertTrue(in != null, "missing " + resource);
        assertArrayEquals(in.readAllBytes(), e.getValue(), e.getKey());
      }
    }
  }
}
