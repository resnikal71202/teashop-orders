# teashop-orders

Producer and schema owner of the `teashop.orders` domain (Java 21, Gradle).
The schema is Protobuf IDL; [protoc-gen-fory](https://github.com/resnikal71202/protoc-gen-fory)
generates Apache Fory code from it for every language.

| Proto package | Topic | Fory type IDs |
|---|---|---|
| `teashop.orders.v1` | `persistent://teashop/orders/events-v1` | 100–199 |

## Setup

Needs JDK 21, [uv](https://docs.astral.sh/uv/), buf and lefthook:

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
```

`PULSAR_SERVICE_URL` defaults to `pulsar://localhost:6650`.

Generated code is not checked in. `./gradlew build` runs
`uv run buf generate --template proto/buf.gen.yaml` (task `generateFory`), which
writes Java and Python to `build/generated/sources/fory/`.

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
| `fixtures-vX.Y.Z.tar.gz` | next release's compat job |

Build the Python package locally: `scripts/build-python-dist.sh 1.0.0 build/dist/python`.
