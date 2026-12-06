package dev.teashop.orders.producer;

import dev.teashop.orders.SampleOrders;
import dev.teashop.orders.v2.Order;
import dev.teashop.orders.v2.OrderStatus;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Buffer/worker pipeline that drives orders through the v2 state machine.
 *
 * <pre>
 *  submit(order) ──put──▶ queue[0] ──take──▶ worker-0 ─┐
 *                         queue[1] ──take──▶ worker-1 ─┼─▶ OrderLifecycle ─▶ EventSink
 *     clock (Advance) ─put─▶ …                   …     ─┘   (state per order)  (v2 + mapped v1)
 * </pre>
 *
 * <ul>
 *   <li><b>Partitioned by order:</b> one bounded {@link LinkedBlockingQueue} per worker; an order
 *       always goes to worker {@code floorMod(orderId.hashCode(), n)}. So one thread owns each
 *       order's state, and its events are published in lifecycle order (as Pulsar's message key and
 *       the consumers' Key_Shared subscriptions expect).
 *   <li><b>Backpressure:</b> queues are bounded and {@code put} blocks. A slow sink stalls {@link
 *       #submit} instead of buffering without limit.
 *   <li><b>Timing:</b> after each step the clock thread puts an {@code Advance} for the order back
 *       into its worker's queue after {@code stepDelay}. Workers never sleep.
 *   <li><b>Shutdown:</b> {@link #awaitIdle} waits until every submitted order reached a terminal
 *       status; {@link #close} stops the clock and the workers (poison pill after the queued work).
 * </ul>
 */
public final class OrderPipeline implements AutoCloseable {
  private sealed interface Command permits Place, Advance, Stop {}

  private record Place(Order order) implements Command {}

  private record Advance(String orderId) implements Command {}

  private record Stop() implements Command {}

  private final List<Worker> workers = new ArrayList<>();
  private final ScheduledExecutorService clock;
  private final Duration stepDelay;
  private final OrderLifecycle lifecycle;
  private final EventSink sink;
  private final Supplier<String> eventIds;
  private final Clock time;
  private final Consumer<String> log;
  private final Object idle = new Object();
  private final AtomicLong failures = new AtomicLong();
  private long active; // guarded by idle
  private boolean closed; // guarded by this

  public OrderPipeline(
      int workerCount,
      int queueCapacity,
      Duration stepDelay,
      OrderLifecycle lifecycle,
      EventSink sink,
      Supplier<String> eventIds,
      Clock time,
      Consumer<String> log) {
    if (workerCount < 1 || queueCapacity < 1) {
      throw new IllegalArgumentException("need at least one worker and a queue capacity >= 1");
    }
    this.stepDelay = stepDelay;
    this.lifecycle = lifecycle;
    this.sink = sink;
    this.eventIds = eventIds;
    this.time = time;
    this.log = log;
    this.clock =
        Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "order-pipeline-clock"));
    for (int i = 0; i < workerCount; i++) {
      Worker worker = new Worker(i, new LinkedBlockingQueue<>(queueCapacity));
      workers.add(worker);
      worker.thread.start();
    }
  }

  /** Hands a new order (status PLACED) to its worker; blocks while that worker's queue is full. */
  public void submit(Order order) throws InterruptedException {
    if (order.getStatus() != OrderStatus.PLACED) {
      throw new IllegalArgumentException("new orders start as PLACED: " + order.getStatus());
    }
    synchronized (idle) {
      active++;
    }
    workerFor(order.getOrderId()).queue.put(new Place(order));
  }

  /** Index of the worker that owns {@code orderId}. */
  public int workerIndex(String orderId) {
    return Math.floorMod(orderId.hashCode(), workers.size());
  }

  /** Waits until every submitted order is DELIVERED or CANCELLED. */
  public boolean awaitIdle(Duration timeout) throws InterruptedException {
    long deadline = System.nanoTime() + timeout.toNanos();
    synchronized (idle) {
      while (active > 0) {
        long left = deadline - System.nanoTime();
        if (left <= 0) return false;
        TimeUnit.NANOSECONDS.timedWait(idle, left);
      }
      return true;
    }
  }

  /** Orders submitted but not yet in a terminal status. */
  public long activeOrders() {
    synchronized (idle) {
      return active;
    }
  }

  /** Events whose {@link EventSink#publish} threw. */
  public long failures() {
    return failures.get();
  }

  /** Stops the clock, then lets each worker finish its queue and stop. */
  @Override
  public synchronized void close() throws InterruptedException {
    if (closed) return;
    closed = true;
    clock.shutdownNow();
    for (Worker worker : workers) worker.queue.put(new Stop());
    for (Worker worker : workers) worker.thread.join();
  }

  private Worker workerFor(String orderId) {
    return workers.get(workerIndex(orderId));
  }

  private void finished() {
    synchronized (idle) {
      if (--active == 0) idle.notifyAll();
    }
  }

  private final class Worker implements Runnable {
    final BlockingQueue<Command> queue;
    final Thread thread;
    // Only touched by this worker's thread.
    private final Map<String, Order> orders = new HashMap<>();

    Worker(int index, BlockingQueue<Command> queue) {
      this.queue = queue;
      this.thread = new Thread(this, "order-worker-" + index);
    }

    @Override
    public void run() {
      try {
        while (true) {
          switch (queue.take()) {
            case Place p -> place(p.order());
            case Advance a -> advance(a.orderId());
            case Stop s -> {
              return;
            }
          }
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }

    private void place(Order order) {
      orders.put(order.getOrderId(), order);
      emit(order, OrderStatus.UNSPECIFIED);
      schedule(order.getOrderId());
    }

    private void advance(String orderId) {
      Order order = orders.get(orderId);
      if (order == null) return;
      OrderStatus previous = order.getStatus();
      Optional<OrderStatus> next = lifecycle.next(previous);
      if (next.isEmpty()) {
        done(orderId);
        return;
      }
      order.setStatus(next.get());
      emit(order, previous);
      if (OrderLifecycle.isTerminal(next.get())) {
        done(orderId);
      } else {
        schedule(orderId);
      }
    }

    private void emit(Order order, OrderStatus previous) {
      try {
        sink.publish(SampleOrders.event(eventIds.get(), time.instant(), order, previous));
      } catch (Exception e) {
        failures.incrementAndGet();
        log.accept("publish failed for " + order.getOrderId() + ": " + e);
      }
    }

    private void schedule(String orderId) {
      clock.schedule(
          () -> {
            try {
              queue.put(new Advance(orderId));
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          },
          stepDelay.toMillis(),
          TimeUnit.MILLISECONDS);
    }

    private void done(String orderId) {
      orders.remove(orderId);
      finished();
    }
  }
}
