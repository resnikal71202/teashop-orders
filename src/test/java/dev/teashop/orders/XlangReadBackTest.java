package dev.teashop.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.teashop.orders.fixtures.WriteFixtures;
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
  private record Major(
      String name, Map<String, byte[]> fixtures, Map<String, Function<byte[], Object>> decoders) {}

  private static final List<Major> MAJORS =
      List.of(
          new Major(
              "v1",
              WriteFixtures.v1(),
              Map.of(
                  "OrderEvent", dev.teashop.orders.v1.OrderEvent::fromBytes,
                  "Order", dev.teashop.orders.v1.Order::fromBytes,
                  "OrderLine", dev.teashop.orders.v1.OrderLine::fromBytes)),
          new Major(
              "v2",
              WriteFixtures.v2(),
              Map.of(
                  "OrderEvent", dev.teashop.orders.v2.OrderEvent::fromBytes,
                  "Order", dev.teashop.orders.v2.Order::fromBytes,
                  "OrderLine", dev.teashop.orders.v2.OrderLine::fromBytes,
                  "Money", dev.teashop.orders.v2.Money::fromBytes)));

  @TestFactory
  Stream<DynamicTest> bytesWrittenByOtherLanguagesDecodeToTheFixtures() throws IOException {
    Path root = Path.of(System.getProperty("xlang.dir", "build/xlang"));
    List<Path> langs;
    try (Stream<Path> dirs = Files.list(root)) {
      langs = dirs.filter(Files::isDirectory).sorted().toList();
    }
    assertFalse(langs.isEmpty(), "nothing in " + root + "; run scripts/xlang.sh <lang>");
    return langs.stream().flatMap(lang -> MAJORS.stream().flatMap(major -> tests(lang, major)));
  }

  private static Stream<DynamicTest> tests(Path lang, Major major) {
    assertEquals(major.fixtures().keySet(), major.decoders().keySet(), major.name());
    return major.decoders().keySet().stream()
        .sorted()
        .map(name ->
            DynamicTest.dynamicTest(
                lang.getFileName() + " " + major.name() + "/" + name,
                () -> {
                  Function<byte[], Object> decode = major.decoders().get(name);
                  byte[] back =
                      Files.readAllBytes(lang.resolve(major.name() + "/" + name + ".bin"));
                  assertEquals(decode.apply(major.fixtures().get(name)), decode.apply(back));
                }));
  }
}
