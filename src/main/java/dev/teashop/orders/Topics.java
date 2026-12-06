package dev.teashop.orders;

/** Pulsar topics, one per major version of the schema (PLAN.md §2). */
public final class Topics {
  /** Carries {@link dev.teashop.orders.v1.OrderEvent}. */
  public static final String EVENTS_V1 = "persistent://teashop/orders/events-v1";

  private Topics() {}
}
