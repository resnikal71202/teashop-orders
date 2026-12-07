# teashop-orders

Producer and schema owner of the `teashop.orders` domain (Java 21, Gradle).
The schema is Protobuf IDL; [protoc-gen-fory](https://github.com/resnikal71202/protoc-gen-fory)
generates Apache Fory code from it for every language.

| Proto package | Topic | Fory type IDs |
|---|---|---|
| `teashop.orders.v1` | `persistent://teashop/orders/events-v1` | 100–199 |
| `teashop.orders.v2` | `persistent://teashop/orders/events-v2` | 200–299 |

v2 adds `Money` (amount + currency), the statuses PACKED and DELIVERED and
`OrderEvent.previous_status`. Since 1.1.0 the producer publishes both
(dual publish): every v2 event goes to events-v2, and its v1 mapping goes to events-v1
if the v1 status changed (`V1Mapping`: PACKED → PAID, DELIVERED → SHIPPED; no
v1 event for PAID → PACKED and SHIPPED → DELIVERED). v1 consumers see the same
lifecycle and the same bytes as before.

## Producer

```
submit(order) ─put─▶ queue[i] ─take─▶ worker-i ─▶ OrderLifecycle ─▶ DualPublisher ─▶ events-v2
clock ─(Advance after --step-ms)─put─┘           (state per order)                  └▶ events-v1
```

`OrderPipeline` has one bounded `LinkedBlockingQueue` per worker thread. An order
always goes to worker `floorMod(orderId.hashCode(), n)`, so one thread owns its
state and its events stay in order. A full queue blocks `submit` (backpressure).
`OrderLifecycle` is the v2 state machine: PLACED → PAID → PACKED → SHIPPED →
DELIVERED, or PLACED → CANCELLED (`--cancel-rate`).

## Setup

Needs JDK 21, [uv](https://docs.astral.sh/uv/), buf and lefthook; the Dart package and
the Dart xlang check also need the Dart SDK (≥ 3.7), the npm package Node.js (≥ 22):

```bash
brew install openjdk@21 uv buf lefthook node
lefthook install
uv sync
```

## Build and run

```bash
./gradlew build                                  # generates Fory code, compiles, unit tests
./gradlew run --args="--orders 5 --step-ms 1000"   # demo orders through the lifecycle
./gradlew integrationTest                        # needs Pulsar (teashop-infra)
./gradlew writeFixtures                          # golden binaries in fixtures/vN/
scripts/xlang.sh ts && ./gradlew xlangTest       # cross-language check (xlang/README.md)
scripts/compat.sh                                # against the last release (needs gh)
```

`PULSAR_SERVICE_URL` defaults to `pulsar://localhost:6650`.

Generated code is not checked in. `./gradlew build` runs
`uv run buf generate --template proto/buf.gen.yaml` (task `generateFory`), which
writes Java, Python, Dart and TypeScript to `build/generated/sources/fory/`.

Producer options: `--orders` (3), `--interval-ms` (500), `--step-ms` (1000),
`--workers` (4), `--queue-capacity` (64), `--cancel-rate` (0.1).

## Dependencies

Locked like `uv.lock`, for Gradle too:

| File | Pins |
|---|---|
| `uv.lock` | buf tooling: protoc-gen-fory, fory-compiler, ruff (versions + hashes) |
| `npm/package-lock.json` | npm package build: TypeScript, tsx, @apache-fory/core |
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
- Inside `vN`, only new fields and new types are allowed. Anything else needs `vN+1`:
  removing, renaming or changing a field or type, and also **a new enum value or
  oneof case**. Old readers in Java, Python, Dart and TypeScript fail on an unknown
  enum value, and Rust silently reads it as the default.
- Signed integers are `sint32`/`sint64`: fory-compiler 1.7.8 maps proto
  `int32`/`int64` to unsigned Fory types.

## Versioning

| Schema change since the last release | Bump |
|---|---|
| none (app code only) | patch |
| new field, message, enum or package `vN` | minor |
| package `vN` removed | major |
| anything else inside `vN` | forbidden, add `vN+1` |

`scripts/semver-check.sh` checks this with `fory-semver-check` (protoc-gen-fory) before
a push that touches `.proto` files and in CI. On a release tag it also fails if the
version is too low, before anything is published. A larger bump is fine.

```bash
scripts/semver-check.sh          # which bump does my change need?
scripts/semver-check.sh 1.2.0    # is this version high enough? (on the commit to tag)
```

## Releases

Push a tag `vX.Y.Z`. The release workflow runs CI and then creates the GitHub
release `vX.Y.Z` with these assets:

| Asset | Consumers |
|---|---|
| `teashop_orders-X.Y.Z-py3-none-any.whl`, `teashop_orders-X.Y.Z.tar.gz` | `uv add "teashop-orders @ https://github.com/resnikal71202/teashop-orders/releases/download/vX.Y.Z/teashop_orders-X.Y.Z-py3-none-any.whl"` |
| `teashop_orders-dart-X.Y.Z.tar.gz` | Dart, through the pub repository below |
| `teashop-orders-X.Y.Z.tgz` | `npm install https://github.com/resnikal71202/teashop-orders/releases/download/vX.Y.Z/teashop-orders-X.Y.Z.tgz` |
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

npm: one entry point per major version, CommonJS with type declarations
(`@apache-fory/core` 1.7.8 is CommonJS only; Vite and esbuild convert it):

```ts
import { deserializeOrderEvent, OrderStatus } from "teashop-orders/v2";
```

Build the packages locally:

```bash
scripts/build-python-dist.sh 1.1.0 build/dist/python
scripts/build-dart-package.sh 1.1.0 build/dist/dart
scripts/build-npm-package.sh 1.1.0 build/dist/npm
```
