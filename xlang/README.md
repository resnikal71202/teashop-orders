# xlang: cross-language check of the generated code

Java writes golden fixtures (`./gradlew writeFixtures` → `fixtures/vN/*.bin`).
Each language here reads them with its *packaged* code (the wheel, the Dart
archive, the npm tarball), checks the decoded fields, serializes the values again
and writes the bytes to `build/xlang/<lang>/vN/`. `./gradlew xlangTest` then decodes those bytes
in Java and compares them with the originals.

```bash
./gradlew writeFixtures
scripts/xlang.sh python   # or dart, ts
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

## Known issue: TypeScript and Java

foryc 1.7.8 generates `new Fory({ ref: MODEL_NEEDS_REF })` per file, with
`MODEL_NEEDS_REF = false` when the model has no shared references. Java cannot
read those bytes either ("Deserialize failed"). `scripts/build-npm-package.sh`
sets it to `true` in the packaged sources, and fails if foryc stops emitting that
line.

## compat: against the last release

`scripts/compat.sh` (CI job `compat`) downloads the previous release's wheel and
fixtures. The old wheel must read the new fixtures (majors it does not know are
skipped), and the new wheel must read the old fixtures
(`xlang/python/compat.py`: decode, encode, decode, compare). In Java,
`OrderEventSerializationTest.v1FixturesMatchRelease10` checks that the v1 bytes, now
mapped from v2, are identical to release 1.0.x.
