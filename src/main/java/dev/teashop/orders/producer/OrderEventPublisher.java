package dev.teashop.orders.producer;

import dev.teashop.orders.Topics;
import dev.teashop.orders.v1.OrderEvent;
import org.apache.pulsar.client.api.MessageId;
import org.apache.pulsar.client.api.Producer;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.PulsarClientException;
import org.apache.pulsar.client.api.Schema;

/**
 * Publishes v1 order events as Fory bytes. Pulsar's schema registry is not used (Schema.BYTES); the
 * message key is the order id, so events of one order stay in order.
 */
public final class OrderEventPublisher implements AutoCloseable {
  private final Producer<byte[]> v1;

  public OrderEventPublisher(PulsarClient client) throws PulsarClientException {
    this.v1 =
        client
            .newProducer(Schema.BYTES)
            .topic(Topics.EVENTS_V1)
            .producerName("teashop-orders-v1-" + ProcessHandle.current().pid())
            .create();
  }

  public MessageId publish(OrderEvent event) throws PulsarClientException {
    return v1.newMessage()
        .key(event.getOrder().getOrderId())
        .eventTime(event.getOccurredAt().toEpochMilli())
        .property("event_id", event.getEventId())
        .value(event.toBytes())
        .send();
  }

  @Override
  public void close() throws PulsarClientException {
    v1.close();
  }
}
