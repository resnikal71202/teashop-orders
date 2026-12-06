package dev.teashop.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.teashop.orders.producer.OrderLifecycle;
import dev.teashop.orders.v2.OrderStatus;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OrderLifecycleTest {
  @Test
  void happyPath() {
    var lifecycle = new OrderLifecycle(0.1, () -> 0.5);
    assertEquals(Optional.of(OrderStatus.PAID), lifecycle.next(OrderStatus.PLACED));
    assertEquals(Optional.of(OrderStatus.PACKED), lifecycle.next(OrderStatus.PAID));
    assertEquals(Optional.of(OrderStatus.SHIPPED), lifecycle.next(OrderStatus.PACKED));
    assertEquals(Optional.of(OrderStatus.DELIVERED), lifecycle.next(OrderStatus.SHIPPED));
  }

  @Test
  void cancelBelowRate() {
    var lifecycle = new OrderLifecycle(0.1, () -> 0.05);
    assertEquals(Optional.of(OrderStatus.CANCELLED), lifecycle.next(OrderStatus.PLACED));
  }

  @Test
  void terminalHasNoNext() {
    var lifecycle = new OrderLifecycle(0, () -> 0);
    for (var s : new OrderStatus[] {OrderStatus.DELIVERED, OrderStatus.CANCELLED}) {
      assertTrue(OrderLifecycle.isTerminal(s));
      assertEquals(Optional.empty(), lifecycle.next(s));
    }
    assertEquals(Optional.empty(), lifecycle.next(OrderStatus.UNSPECIFIED));
  }

  @Test
  void rejectsBadRate() {
    assertThrows(IllegalArgumentException.class, () -> new OrderLifecycle(1.5, () -> 0));
  }
}
