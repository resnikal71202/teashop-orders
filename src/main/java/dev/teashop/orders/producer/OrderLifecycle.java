package dev.teashop.orders.producer;

import dev.teashop.orders.v2.OrderStatus;
import java.util.Optional;
import java.util.function.DoubleSupplier;

/**
 * The v2 order state machine.
 *
 * <pre>
 *   PLACED ─▶ PAID ─▶ PACKED ─▶ SHIPPED ─▶ DELIVERED
 *      └────▶ CANCELLED            (with probability cancelRate)
 * </pre>
 *
 * DELIVERED and CANCELLED are terminal.
 */
public final class OrderLifecycle {
  private final double cancelRate;
  private final DoubleSupplier random;

  /**
   * @param cancelRate share of placed orders that get cancelled instead of paid, 0..1
   * @param random uniform values in [0, 1), e.g. {@code ThreadLocalRandom.current()::nextDouble}
   */
  public OrderLifecycle(double cancelRate, DoubleSupplier random) {
    if (cancelRate < 0 || cancelRate > 1) {
      throw new IllegalArgumentException("cancelRate must be in [0, 1]: " + cancelRate);
    }
    this.cancelRate = cancelRate;
    this.random = random;
  }

  /** The next status, or empty if {@code status} is terminal. */
  public Optional<OrderStatus> next(OrderStatus status) {
    return Optional.ofNullable(
        switch (status) {
          case PLACED ->
              random.getAsDouble() < cancelRate ? OrderStatus.CANCELLED : OrderStatus.PAID;
          case PAID -> OrderStatus.PACKED;
          case PACKED -> OrderStatus.SHIPPED;
          case SHIPPED -> OrderStatus.DELIVERED;
          case DELIVERED, CANCELLED, UNSPECIFIED -> null;
        });
  }

  public static boolean isTerminal(OrderStatus status) {
    return status == OrderStatus.DELIVERED || status == OrderStatus.CANCELLED;
  }
}
