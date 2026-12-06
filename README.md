# teashop-orders

Producer and schema owner of the `teashop.orders` domain (Java 21). Publishes
generated artifacts for Python, TypeScript and Dart on `dist/*` branches.

Topics: writes `persistent://teashop/orders/events-v1` and `events-v2`.

## Setup

```bash
brew install lefthook bufbuild/buf/buf
lefthook install
```

Pulsar for local runs: see `teashop-infra`.
