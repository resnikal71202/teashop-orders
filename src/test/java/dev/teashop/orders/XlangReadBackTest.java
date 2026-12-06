package dev.teashop.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.teashop.orders.fixtures.WriteFixtures;
import dev.teashop.orders.v1.Order;
import dev.teashop.orders.v1.OrderEvent;
import dev.teashop.orders.v1.OrderLine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;

/**
 * Second half of the xlang check (PLAN.md §4, job 6): every language in {@code build/xlang/<lang>/}
 * read the Java fixtures and wrote the values back. Java decodes those bytes and compares them with
 * the original values. Run {@code scripts/xlang.sh <lang>} first.
 */
@Tag("xlang")
class XlangReadBackTest {
  private static final Map<String, Function<byte[], Object>> V1 =
      Map.of(
          "OrderEvent", OrderEvent::fromBytes,
          "Order", Order::fromBytes,
          "OrderLine", OrderLine::fromBytes);

  @TestFactory
  Stream<DynamicTest> bytesWrittenByOtherLanguagesDecodeToTheFixtures() throws IOException {
    Path root = Path.of(System.getProperty("xlang.dir", "build/xlang"));
    List<Path> langs;
    try (Stream<Path> dirs = Files.list(root)) {
      langs = dirs.filter(Files::isDirectory).sorted().toList();
    }
    assertFalse(langs.isEmpty(), "nothing in " + root + "; run scripts/xlang.sh <lang>");
    Map<String, byte[]> fixtures = WriteFixtures.v1();

    return langs.stream()
        .flatMap(lang ->
            V1.keySet().stream()
                .sorted()
                .map(name ->
                    DynamicTest.dynamicTest(
                        lang.getFileName() + " v1/" + name,
                        () -> {
                          Function<byte[], Object> decode = V1.get(name);
                          byte[] back = Files.readAllBytes(lang.resolve("v1/" + name + ".bin"));
                          assertEquals(decode.apply(fixtures.get(name)), decode.apply(back));
                        })));
  }
}
