package dev.teashop.orders.producer;

import dev.teashop.orders.SampleOrders;
import dev.teashop.orders.v1.Order;
import dev.teashop.orders.v1.OrderStatus;
import java.time.Instant;
import java.util.UUID;
import org.apache.pulsar.client.api.PulsarClient;

/**
 * Demo producer: places orders and moves each through PLACED → PAID → SHIPPED.
 *
 * <pre>
 *   ./gradlew run --args="--orders 5 --interval-ms 1000"
 * </pre>
 *
 * PULSAR_SERVICE_URL defaults to pulsar://localhost:6650.
 */
public final class ProducerApp {
  public static void main(String[] args) throws Exception {
    int orders = 3;
    long intervalMs = 500;
    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--orders" -> orders = Integer.parseInt(args[++i]);
        case "--interval-ms" -> intervalMs = Long.parseLong(args[++i]);
        default -> throw new IllegalArgumentException("unknown argument: " + args[i]);
      }
    }
    String url = System.getenv().getOrDefault("PULSAR_SERVICE_URL", "pulsar://localhost:6650");
    SampleOrders samples = new SampleOrders(System.nanoTime());

    try (PulsarClient client = PulsarClient.builder().serviceUrl(url).build();
        OrderEventPublisher publisher = new OrderEventPublisher(client)) {
      for (int n = 0; n < orders; n++) {
        Order order = samples.nextOrder("ord-" + UUID.randomUUID(), Instant.now());
        for (OrderStatus status :
            new OrderStatus[] {OrderStatus.PLACED, OrderStatus.PAID, OrderStatus.SHIPPED}) {
          order.setStatus(status);
          var event = SampleOrders.event(UUID.randomUUID().toString(), Instant.now(), order);
          var id = publisher.publish(event);
          System.out.printf(
              "published %s %s %s (%d cents) as %s%n",
              order.getOrderId(), status, order.getCustomerId(), order.getTotalCents(), id);
          Thread.sleep(intervalMs);
        }
      }
    }
  }

  private ProducerApp() {}
}
