package dev.teashop.orders.producer;

import dev.teashop.orders.SampleOrders;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.apache.pulsar.client.api.PulsarClient;

/**
 * Demo producer: places orders and lets {@link OrderPipeline} move each one through the v2
 * lifecycle, publishing v2 and the mapped v1 events (dual publish).
 *
 * <pre>
 *   ./gradlew run --args="--orders 5 --interval-ms 1000 --step-ms 1500"
 * </pre>
 *
 * <table>
 *   <caption>Options</caption>
 *   <tr><td>--orders</td><td>orders to place (default 3)</td></tr>
 *   <tr><td>--interval-ms</td><td>pause between new orders (default 500)</td></tr>
 *   <tr><td>--step-ms</td><td>pause between status changes of one order (default 1000)</td></tr>
 *   <tr><td>--workers</td><td>worker threads (default 4)</td></tr>
 *   <tr><td>--queue-capacity</td><td>bounded queue size per worker (default 64)</td></tr>
 *   <tr><td>--cancel-rate</td><td>share of orders cancelled after PLACED (default 0.1)</td></tr>
 * </table>
 *
 * PULSAR_SERVICE_URL defaults to pulsar://localhost:6650.
 */
public final class ProducerApp {
  public static void main(String[] args) throws Exception {
    int orders = 3;
    long intervalMs = 500;
    long stepMs = 1000;
    int workers = 4;
    int capacity = 64;
    double cancelRate = 0.1;
    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--orders" -> orders = Integer.parseInt(args[++i]);
        case "--interval-ms" -> intervalMs = Long.parseLong(args[++i]);
        case "--step-ms" -> stepMs = Long.parseLong(args[++i]);
        case "--workers" -> workers = Integer.parseInt(args[++i]);
        case "--queue-capacity" -> capacity = Integer.parseInt(args[++i]);
        case "--cancel-rate" -> cancelRate = Double.parseDouble(args[++i]);
        default -> throw new IllegalArgumentException("unknown argument: " + args[i]);
      }
    }
    String url = System.getenv().getOrDefault("PULSAR_SERVICE_URL", "pulsar://localhost:6650");
    SampleOrders samples = new SampleOrders(System.nanoTime());
    var lifecycle = new OrderLifecycle(cancelRate, () -> ThreadLocalRandom.current().nextDouble());
    boolean failed;

    try (PulsarClient client = PulsarClient.builder().serviceUrl(url).build();
        DualPublisher publisher = new DualPublisher(client, System.out::println);
        OrderPipeline pipeline =
            new OrderPipeline(
                workers,
                capacity,
                Duration.ofMillis(stepMs),
                lifecycle,
                publisher,
                () -> UUID.randomUUID().toString(),
                Clock.systemUTC(),
                System.err::println)) {
      for (int n = 0; n < orders; n++) {
        pipeline.submit(samples.nextOrder("ord-" + UUID.randomUUID(), Instant.now()));
        Thread.sleep(intervalMs);
      }
      Duration timeout = Duration.ofMillis(stepMs * 6 + 30_000);
      if (!pipeline.awaitIdle(timeout)) {
        System.err.printf("%d orders still active after %s%n", pipeline.activeOrders(), timeout);
      }
      pipeline.close(); // before checking: pending sends complete when the publisher flushes
      publisher.close();
      failed = pipeline.failures() > 0 || publisher.failures() > 0;
      if (failed) {
        System.err.printf(
            "failures: pipeline %d, pulsar %d%n", pipeline.failures(), publisher.failures());
      }
    }
    if (failed) System.exit(1);
  }

  private ProducerApp() {}
}
