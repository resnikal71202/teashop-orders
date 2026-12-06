package dev.teashop.orders.producer;

import dev.teashop.orders.v2.OrderEvent;

/** Where the pipeline's workers hand over v2 events. Called from worker threads. */
@FunctionalInterface
public interface EventSink {
  /**
   * Publishes one event. The event's order is changed by the worker afterwards, so implementations
   * must serialize it before returning.
   */
  void publish(OrderEvent event) throws Exception;
}
