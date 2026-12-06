package dev.teashop.orders.producer;

import dev.teashop.orders.Topics;
import dev.teashop.orders.V1Mapping;
import dev.teashop.orders.v2.OrderEvent;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.apache.pulsar.client.api.MessageId;
import org.apache.pulsar.client.api.Producer;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.PulsarClientException;
import org.apache.pulsar.client.api.Schema;

/**
 * Dual publish (phases 4–6): every v2 event goes to events-v2, its v1 mapping (if the v1 status
 * changed, see {@link V1Mapping}) to events-v1.
 *
 * <p>Payloads are Fory bytes (Schema.BYTES, no schema registry). The key is the order id, so one
 * order's events stay in order on each topic. Sends are asynchronous: the Pulsar client keeps its
 * own pending queue; ordering per producer is preserved. {@link #close()} flushes.
 */
public final class DualPublisher implements EventSink, AutoCloseable {
  private final Producer<byte[]> v1;
  private final Producer<byte[]> v2;
  private final Consumer<String> log;
  private final AtomicLong failures = new AtomicLong();
  private boolean closed; // guarded by this

  public DualPublisher(PulsarClient client, Consumer<String> log) throws PulsarClientException {
    String suffix = "-" + ProcessHandle.current().pid();
    this.v1 = producer(client, Topics.EVENTS_V1, "teashop-orders-v1" + suffix);
    this.v2 = producer(client, Topics.EVENTS_V2, "teashop-orders-v2" + suffix);
    this.log = log;
  }

  private static Producer<byte[]> producer(PulsarClient client, String topic, String name)
      throws PulsarClientException {
    return client.newProducer(Schema.BYTES).topic(topic).producerName(name).create();
  }

  @Override
  public void publish(OrderEvent event) {
    String orderId = event.getOrder().getOrderId();
    long at = event.getOccurredAt().toEpochMilli();
    String status = event.getOrder().getStatus().name();
    // Serialize now: the worker changes the order after this call returns.
    send(v2, orderId, at, event.getEventId(), event.toBytes(), "v2 " + orderId + " " + status);
    V1Mapping.event(event)
        .ifPresent(v1Event ->
            send(
                v1,
                orderId,
                at,
                v1Event.getEventId(),
                v1Event.toBytes(),
                "v1 " + orderId + " " + v1Event.getOrder().getStatus().name()));
  }

  private CompletableFuture<MessageId> send(
      Producer<byte[]> producer, String key, long at, String eventId, byte[] bytes, String what) {
    return producer
        .newMessage()
        .key(key)
        .eventTime(at)
        .property("event_id", eventId)
        .value(bytes)
        .sendAsync()
        .whenComplete((id, error) -> {
          if (error != null) {
            failures.incrementAndGet();
            log.accept("FAILED " + what + ": " + error);
          } else {
            log.accept("published " + what + " as " + id);
          }
        });
  }

  /** Sends that failed so far. */
  public long failures() {
    return failures.get();
  }

  @Override
  public synchronized void close() throws PulsarClientException {
    if (closed) return;
    closed = true;
    try {
      v2.flush();
      v1.flush();
    } finally {
      v2.close();
      v1.close();
    }
  }
}
