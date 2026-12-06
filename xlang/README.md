# xlang: cross-language check of the generated code

Java writes golden fixtures (`./gradlew writeFixtures` → `fixtures/v1/*.bin`).
Each language here reads them with its *packaged* code (the wheel, the Dart
archive), checks the decoded fields, serializes the values again and writes the
bytes to `build/xlang/<lang>/v1/`. `./gradlew xlangTest` then decodes those bytes
in Java and compares them with the originals.

```bash
./gradlew writeFixtures
scripts/xlang.sh python   # or dart
./gradlew xlangTest
```

## Known issue: Dart `toBytes()` and Java

foryc 1.7.8 generates Dart `toBytes()` as `serialize(this)`, without reference
tracking. The Java and Python code of the same schema track references
(`withRefTracking(true)`, `ref=True`). Java cannot read the Dart default
(`ArrayIndexOutOfBoundsException` in `MapRefReader`); Python can. The xlang
writer therefore calls `V1ForyModule.getFory().serialize(value, trackRef: true)`.
Dart code that publishes events for Java consumers must do the same. The Dart UI
only reads, so it is not affected.
