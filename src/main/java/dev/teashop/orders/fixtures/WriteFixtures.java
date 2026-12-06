package dev.teashop.orders.fixtures;

import dev.teashop.orders.SampleOrders;
import dev.teashop.orders.v1.Order;
import dev.teashop.orders.v1.OrderEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes golden Fory binaries, one per message and major version: {@code <dir>/v1/<Message>.bin}.
 * Other languages read them in the xlang and compat tests. Output is deterministic.
 */
public final class WriteFixtures {
  /** Fixed inputs, so every run (and every release) writes the same bytes. */
  public static Map<String, byte[]> v1() {
    Instant placedAt = Instant.parse("2026-01-15T09:30:00.123Z");
    Order order = new SampleOrders(42).nextOrder("ord-fixture-1", placedAt);
    OrderEvent event =
        SampleOrders.event("evt-fixture-1", Instant.parse("2026-01-15T09:30:01Z"), order);

    Map<String, byte[]> out = new LinkedHashMap<>();
    out.put("OrderLine", order.getLines().getFirst().toBytes());
    out.put("Order", order.toBytes());
    out.put("OrderEvent", event.toBytes());
    return out;
  }

  public static void main(String[] args) throws IOException {
    Path dir = Path.of(args.length > 0 ? args[0] : "fixtures").resolve("v1");
    Files.createDirectories(dir);
    for (var e : v1().entrySet()) {
      Path file = dir.resolve(e.getKey() + ".bin");
      Files.write(file, e.getValue());
      System.out.printf("%s (%d bytes)%n", file, e.getValue().length);
    }
  }

  private WriteFixtures() {}
}
