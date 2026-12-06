package dev.teashop.orders.fixtures;

import dev.teashop.orders.SampleOrders;
import dev.teashop.orders.V1Mapping;
import dev.teashop.orders.v2.Order;
import dev.teashop.orders.v2.OrderEvent;
import dev.teashop.orders.v2.OrderStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes golden Fory binaries, one per message and major version: {@code <dir>/vN/<Message>.bin}.
 * Other languages read them in the xlang and compat tests. Output is deterministic.
 *
 * <p>v1 is mapped from the v2 sample, like the producer does during dual publish; its bytes are the
 * same as in release 1.0.x (checked by OrderEventSerializationTest).
 */
public final class WriteFixtures {
  private static final Instant PLACED_AT = Instant.parse("2026-01-15T09:30:00.123Z");
  private static final Instant OCCURRED_AT = Instant.parse("2026-01-15T09:30:01Z");

  /** The fixture order (v2): status PLACED, 3 lines, EUR. */
  public static Order order() {
    return new SampleOrders(42).nextOrder("ord-fixture-1", PLACED_AT);
  }

  public static Map<String, byte[]> v1() {
    var order = V1Mapping.order(order());
    var event = new dev.teashop.orders.v1.OrderEvent();
    event.setEventId("evt-fixture-1");
    event.setOccurredAt(OCCURRED_AT);
    event.setOrder(order);

    Map<String, byte[]> out = new LinkedHashMap<>();
    out.put("OrderLine", order.getLines().getFirst().toBytes());
    out.put("Order", order.toBytes());
    out.put("OrderEvent", event.toBytes());
    return out;
  }

  /** v2: the PLACED → PAID change of the fixture order. */
  public static Map<String, byte[]> v2() {
    Order order = order();
    order.setStatus(OrderStatus.PAID);
    OrderEvent event = SampleOrders.event("evt-fixture-2", OCCURRED_AT, order, OrderStatus.PLACED);

    Map<String, byte[]> out = new LinkedHashMap<>();
    out.put("Money", order.getTotal().toBytes());
    out.put("OrderLine", order.getLines().getFirst().toBytes());
    out.put("Order", order.toBytes());
    out.put("OrderEvent", event.toBytes());
    return out;
  }

  public static void main(String[] args) throws IOException {
    Path root = Path.of(args.length > 0 ? args[0] : "fixtures");
    write(root.resolve("v1"), v1());
    write(root.resolve("v2"), v2());
  }

  private static void write(Path dir, Map<String, byte[]> files) throws IOException {
    Files.createDirectories(dir);
    for (var e : files.entrySet()) {
      Path file = dir.resolve(e.getKey() + ".bin");
      Files.write(file, e.getValue());
      System.out.printf("%s (%d bytes)%n", file, e.getValue().length);
    }
  }

  private WriteFixtures() {}
}
