package dev.teashop.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.teashop.orders.producer.EventSink;
import dev.teashop.orders.producer.OrderLifecycle;
import dev.teashop.orders.producer.OrderPipeline;
import dev.teashop.orders.v2.OrderEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class OrderPipelineTest {
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-03-01T10:00:00Z"), ZoneOffset.UTC);

  /** What the sink saw: status names per order, and the thread that published them. */
  private record Seen(String status, String previous, String thread) {}

  private static OrderPipeline pipeline(
      int workers, int capacity, double cancelRate, EventSink sink) {
    AtomicInteger ids = new AtomicInteger();
    return new OrderPipeline(
        workers,
        capacity,
        Duration.ofMillis(5),
        new OrderLifecycle(cancelRate, () -> 0.5),
        sink,
        () -> "evt-" + ids.incrementAndGet(),
        CLOCK,
        msg -> {});
  }

  @Test
  void everyOrderRunsItsLifecycleInOrderOnOneThread() throws Exception {
    Map<String, List<Seen>> seen = new ConcurrentHashMap<>();
    EventSink sink =
        e ->
            seen.computeIfAbsent(e.getOrder().getOrderId(), k -> new CopyOnWriteArrayList<>())
                .add(
                    new Seen(
                        e.getOrder().getStatus().name(),
                        e.getPreviousStatus().name(),
                        Thread.currentThread().getName()));
    SampleOrders samples = new SampleOrders(11);
    try (OrderPipeline pipeline = pipeline(4, 16, 0, sink)) {
      for (int i = 0; i < 40; i++) pipeline.submit(samples.nextOrder("ord-" + i, CLOCK.instant()));
      assertTrue(pipeline.awaitIdle(Duration.ofSeconds(20)));
      assertEquals(0, pipeline.activeOrders());

      assertEquals(40, seen.size());
      seen.forEach((orderId, events) -> {
        assertEquals(
            List.of("PLACED", "PAID", "PACKED", "SHIPPED", "DELIVERED"),
            events.stream().map(Seen::status).toList(),
            orderId);
        assertEquals(
            List.of("UNSPECIFIED", "PLACED", "PAID", "PACKED", "SHIPPED"),
            events.stream().map(Seen::previous).toList(),
            orderId);
        String thread = "order-worker-" + pipeline.workerIndex(orderId);
        assertTrue(events.stream().allMatch(s -> s.thread().equals(thread)), orderId);
      });
    }
  }

  @Test
  void cancelledOrdersStopAfterTwoEvents() throws Exception {
    List<String> statuses = new CopyOnWriteArrayList<>();
    try (OrderPipeline pipeline =
        pipeline(1, 4, 1.0, e -> statuses.add(e.getOrder().getStatus().name()))) {
      pipeline.submit(new SampleOrders(1).nextOrder("ord-c", CLOCK.instant()));
      assertTrue(pipeline.awaitIdle(Duration.ofSeconds(5)));
    }
    assertEquals(List.of("PLACED", "CANCELLED"), statuses);
  }

  @Test
  void fullQueueBlocksSubmit() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    CountDownLatch firstPublish = new CountDownLatch(1);
    EventSink blocking =
        e -> {
          firstPublish.countDown();
          release.await();
        };
    SampleOrders samples = new SampleOrders(5);
    try (OrderPipeline pipeline = pipeline(1, 1, 1.0, blocking)) {
      pipeline.submit(samples.nextOrder("ord-a", CLOCK.instant())); // taken, worker blocks in sink
      assertTrue(firstPublish.await(5, TimeUnit.SECONDS));
      pipeline.submit(samples.nextOrder("ord-b", CLOCK.instant())); // fills the queue (capacity 1)

      List<Throwable> errors = new ArrayList<>();
      CountDownLatch thirdSubmitted = new CountDownLatch(1);
      Thread submitter =
          Thread.ofPlatform()
              .start(() -> {
                try {
                  pipeline.submit(samples.nextOrder("ord-c", CLOCK.instant()));
                  thirdSubmitted.countDown();
                } catch (Throwable t) {
                  errors.add(t);
                }
              });
      assertFalse(thirdSubmitted.await(200, TimeUnit.MILLISECONDS), "submit should block");

      release.countDown();
      assertTrue(thirdSubmitted.await(5, TimeUnit.SECONDS));
      submitter.join();
      assertTrue(errors.isEmpty(), errors.toString());
      assertTrue(pipeline.awaitIdle(Duration.ofSeconds(5)));
    }
  }

  @Test
  void sinkFailuresAreCountedAndOrdersStillFinish() throws Exception {
    EventSink failing =
        (OrderEvent e) -> {
          throw new IllegalStateException("broker down");
        };
    try (OrderPipeline pipeline = pipeline(2, 4, 0, failing)) {
      pipeline.submit(new SampleOrders(2).nextOrder("ord-f", CLOCK.instant()));
      assertTrue(pipeline.awaitIdle(Duration.ofSeconds(5)));
      assertEquals(5, pipeline.failures());
    }
  }
}
