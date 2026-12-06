package dev.teashop.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.teashop.orders.producer.DualPublisher;
import dev.teashop.orders.producer.OrderLifecycle;
import dev.teashop.orders.producer.OrderPipeline;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
 * One order through the pipeline (no cancellation) with dual publish; readers on both topics check
 * what consumers see. Readers keep no durable subscription, so a shared Pulsar stays clean.
 */
@Tag("integration")
class PulsarIntegrationTest {
  @Test
  void dualPublishWritesV2LifecycleAndMappedV1() throws Exception {
    String url = System.getenv().getOrDefault("PULSAR_SERVICE_URL", "pulsar://localhost:6650");
    String orderId = "ord-it-" + UUID.randomUUID();

    try (PulsarClient client = PulsarClient.builder().serviceUrl(url).build();
        Reader<byte[]> r1 = reader(client, Topics.EVENTS_V1);
        Reader<byte[]> r2 = reader(client, Topics.EVENTS_V2)) {
      try (DualPublisher publisher = new DualPublisher(client, System.out::println);
          OrderPipeline pipeline =
              new OrderPipeline(
                  2,
                  8,
                  Duration.ofMillis(50),
                  new OrderLifecycle(0, () -> 0.5),
                  publisher,
                  () -> UUID.randomUUID().toString(),
                  Clock.systemUTC(),
                  System.out::println)) {
        pipeline.submit(new SampleOrders(1).nextOrder(orderId, Instant.now()));
        assertTrue(pipeline.awaitIdle(Duration.ofSeconds(30)));
        assertEquals(0, pipeline.failures());
      }

      List<dev.teashop.orders.v2.OrderEvent> v2 = new ArrayList<>();
      for (Message<byte[]> m : read(r2, orderId, 5)) {
        var event = dev.teashop.orders.v2.OrderEvent.fromBytes(m.getValue());
        assertEquals(event.getEventId(), m.getProperty("event_id"));
        v2.add(event);
      }
      assertEquals(
          List.of("PLACED", "PAID", "PACKED", "SHIPPED", "DELIVERED"),
          v2.stream().map(e -> e.getOrder().getStatus().name()).toList());
      assertEquals(
          List.of("UNSPECIFIED", "PLACED", "PAID", "PACKED", "SHIPPED"),
          v2.stream().map(e -> e.getPreviousStatus().name()).toList());

      List<dev.teashop.orders.v1.OrderEvent> v1 = new ArrayList<>();
      for (Message<byte[]> m : read(r1, orderId, 3)) {
        v1.add(dev.teashop.orders.v1.OrderEvent.fromBytes(m.getValue()));
      }
      assertEquals(
          List.of("PLACED", "PAID", "SHIPPED"),
          v1.stream().map(e -> e.getOrder().getStatus().name()).toList());
      // v1 events reuse the ids of the v2 events they come from.
      assertEquals(
          List.of(v2.get(0).getEventId(), v2.get(1).getEventId(), v2.get(3).getEventId()),
          v1.stream().map(dev.teashop.orders.v1.OrderEvent::getEventId).toList());
    }
  }

  private static Reader<byte[]> reader(PulsarClient client, String topic) throws Exception {
    return client.newReader(Schema.BYTES).topic(topic).startMessageId(MessageId.latest).create();
  }

  /** The next {@code count} messages with key {@code orderId}; other keys are skipped. */
  private static List<Message<byte[]>> read(Reader<byte[]> reader, String orderId, int count)
      throws Exception {
    List<Message<byte[]>> out = new ArrayList<>();
    while (out.size() < count) {
      Message<byte[]> msg = reader.readNext(30, TimeUnit.SECONDS);
      assertNotNull(msg, "no message within 30 s");
      if (orderId.equals(msg.getKey())) out.add(msg);
    }
    return out;
  }
}
