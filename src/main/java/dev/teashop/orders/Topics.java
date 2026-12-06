package dev.teashop.orders;

/** Pulsar topics, one per major version of the schema (PLAN.md §2). */
public final class Topics {
  /** Carries {@link dev.teashop.orders.v1.OrderEvent}, mapped from v2 during dual publish. */
  public static final String EVENTS_V1 = "persistent://teashop/orders/events-v1";

  /** Carries {@link dev.teashop.orders.v2.OrderEvent}, the source of truth from 1.1.0 on. */
  public static final String EVENTS_V2 = "persistent://teashop/orders/events-v2";

  private Topics() {}
}
