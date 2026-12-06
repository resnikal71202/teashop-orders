package dev.teashop.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import dev.teashop.orders.producer.OrderEventPublisher;
import dev.teashop.orders.v1.OrderEvent;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.pulsar.client.api.Message;
import org.apache.pulsar.client.api.MessageId;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.Reader;
import org.apache.pulsar.client.api.Schema;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Producer writes to events-v1, a test reader reads it back. Uses a Reader (no durable
 * subscription), so running it against a shared Pulsar leaves nothing behind.
 */
@Tag("integration")
class PulsarIntegrationTest {
  @Test
  void publishedEventCanBeReadBack() throws Exception {
    String url = System.getenv().getOrDefault("PULSAR_SERVICE_URL", "pulsar://localhost:6650");
    String orderId = "ord-it-" + UUID.randomUUID();
    OrderEvent sent =
        SampleOrders.event(
            UUID.randomUUID().toString(),
            Instant.now(),
            new SampleOrders(1).nextOrder(orderId, Instant.now()));

    try (PulsarClient client = PulsarClient.builder().serviceUrl(url).build();
        Reader<byte[]> reader =
            client
                .newReader(Schema.BYTES)
                .topic(Topics.EVENTS_V1)
                .startMessageId(MessageId.latest)
                .create();
        OrderEventPublisher publisher = new OrderEventPublisher(client)) {
      publisher.publish(sent);

      OrderEvent received = null;
      while (received == null) {
        Message<byte[]> msg = reader.readNext(30, TimeUnit.SECONDS);
        assertNotNull(msg, "no message within 30 s");
        if (orderId.equals(msg.getKey())) {
          received = OrderEvent.fromBytes(msg.getValue());
          assertEquals(sent.getEventId(), msg.getProperty("event_id"));
        }
      }
      assertEquals(sent, received);
    }
  }
}
