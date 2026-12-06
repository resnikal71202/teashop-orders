# teashop-orders

Producer and schema owner of the `teashop.orders` domain (Java 21, Gradle).
The schema is Protobuf IDL; [protoc-gen-fory](https://github.com/resnikal71202/protoc-gen-fory)
generates Apache Fory code from it for every language.

| Proto package | Topic | Fory type IDs |
|---|---|---|
| `teashop.orders.v1` | `persistent://teashop/orders/events-v1` | 100–199 |

## Setup

Needs JDK 21, [uv](https://docs.astral.sh/uv/), buf and lefthook; the Dart package and
the Dart xlang check also need the Dart SDK (≥ 3.7):

```bash
brew install openjdk@21 uv buf lefthook
lefthook install
uv sync
```

## Build and run

```bash
./gradlew build                                  # generates Fory code, compiles, unit tests
./gradlew run --args="--orders 5 --interval-ms 1000"   # publish demo orders
./gradlew integrationTest                        # needs Pulsar (teashop-infra)
./gradlew writeFixtures                          # golden binaries in fixtures/v1/
scripts/xlang.sh dart && ./gradlew xlangTest     # cross-language check (xlang/README.md)
```

`PULSAR_SERVICE_URL` defaults to `pulsar://localhost:6650`.

Generated code is not checked in. `./gradlew build` runs
`uv run buf generate --template proto/buf.gen.yaml` (task `generateFory`), which
writes Java, Python and Dart to `build/generated/sources/fory/`.

## Dependencies

Locked like `uv.lock`, for Gradle too:

| File | Pins |
|---|---|
| `uv.lock` | buf tooling: protoc-gen-fory, fory-compiler, ruff (versions + hashes) |
| `gradle.lockfile` | every resolved Java dependency, transitive ones included (`LockMode.STRICT`) |
| `buildscript-gradle.lockfile` | Gradle plugins (Spotless) |
| `gradle/verification-metadata.xml` | sha256 of every artifact Gradle downloads, incl. google-java-format |

A dependency that is not in the lock state, or an artifact whose checksum
differs, fails the build. After changing a dependency in `build.gradle.kts`:

```bash
scripts/gradle-lock.sh   # rewrites the lockfiles and checksums; review the diff
```

## Schema rules

- One `.proto` file per message or enum, named after it in snake_case
  (`proto/teashop/orders/v1/order_line.proto`). protoc-gen-fory ≥ 0.1.0a2 merges the
  files of a package, so all files of one package must set the same file options.
- All messages are `evolving` (Fory compatible mode), so added fields are a minor change. `buf generate` enforces it (`require_evolving=true` in `proto/buf.gen.yaml`): a message with `evolving = false` fails the build.
- Changing a field's type, number or name inside `vN` is not allowed; add `vN+1` instead.
- Signed integers are `sint32`/`sint64`: fory-compiler 1.7.8 maps proto
  `int32`/`int64` to unsigned Fory types.

## Releases

Push a tag `vX.Y.Z`. The release workflow runs CI and then creates the GitHub
release `vX.Y.Z` with these assets:

| Asset | Consumers |
|---|---|
| `teashop_orders-X.Y.Z-py3-none-any.whl`, `teashop_orders-X.Y.Z.tar.gz` | `uv add "teashop-orders @ https://github.com/resnikal71202/teashop-orders/releases/download/vX.Y.Z/teashop_orders-X.Y.Z-py3-none-any.whl"` |
| `teashop_orders-dart-X.Y.Z.tar.gz` | Dart, through the pub repository below |
| `fixtures-vX.Y.Z.tar.gz` | next release's compat job |

pub cannot install from an archive URL, so the release also deploys a static pub
repository to GitHub Pages (`.github/workflows/pages.yml`, `scripts/pub-index.py`).
It only serves the version listing; `archive_url` points to the release assets.

```yaml
dependencies:
  teashop_orders:
    hosted: https://resnikal71202.github.io/teashop-orders
    version: ^X.Y.Z
```

```dart
import 'package:teashop_orders/v1.dart';
```

The Dart archive contains the `*.fory.dart` parts, so consumers need no
build_runner for it. Known issue for Dart *writers*: see `xlang/README.md`.

Build the packages locally:

```bash
scripts/build-python-dist.sh 1.0.0 build/dist/python
scripts/build-dart-package.sh 1.0.0 build/dist/dart
```
