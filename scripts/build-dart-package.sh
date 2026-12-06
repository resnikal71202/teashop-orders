#!/usr/bin/env bash
# Builds the Dart package teashop_orders from the generated code.
#
#   scripts/build-dart-package.sh <version> <out-dir>
#
# <out-dir> receives teashop_orders-dart-<version>.tar.gz, a pub package archive
# (pubspec.yaml at the root). The release attaches it to the GitHub release and
# the static pub repository on GitHub Pages points to it (scripts/pub-index.py).
# The name differs from the Python sdist (teashop_orders-<version>.tar.gz).
#
# The *.fory.dart parts are generated here with build_runner, so consumers
# only need package:fory at runtime. Needs the Dart SDK (>= 3.7) on PATH.
set -euo pipefail

version=${1:?version, e.g. 1.0.1}
out=${2:?output directory}
root=$(cd "$(dirname "$0")/.." && pwd)
gen="$root/build/generated/sources/fory/dart"

rm -rf "$gen"
(cd "$root" && uv run --locked buf generate --template proto/buf.gen.yaml)

stage="$root/build/dart-package"
rm -rf "$stage"
mkdir -p "$stage/lib/src"
cp -R "$gen/teashop" "$stage/lib/src/"

majors=()
for dir in "$gen"/teashop/orders/v*/; do
  major=$(basename "$dir")
  echo "export 'src/teashop/orders/$major/$major.dart';" > "$stage/lib/$major.dart"
  majors+=("$major")
done
[[ ${#majors[@]} -gt 0 ]] || { echo "no generated libraries in $gen" >&2; exit 1; }

# Runtime matching the fory-compiler that generated this code.
fory=$(cd "$root" && uv run --locked python -c 'import importlib.metadata as m; print(m.version("fory-compiler"))')

cat > "$stage/pubspec.yaml" <<YAML
name: teashop_orders
version: $version
description: Generated Fory types for teashop.orders (${majors[*]}).
repository: https://github.com/resnikal71202/teashop-orders

environment:
  sdk: ^3.7.0

dependencies:
  fory: $fory

dev_dependencies:
  build_runner: ^2.4.0
YAML

cat > "$stage/README.md" <<MD
# teashop_orders (Dart, generated)

Generated from \`teashop-orders\` $version. The archive is attached to the GitHub
release \`v$version\`; https://resnikal71202.github.io/teashop-orders serves a
pub repository that points to it.

\`\`\`yaml
dependencies:
  teashop_orders:
    hosted: https://resnikal71202.github.io/teashop-orders
    version: ^$version
\`\`\`

| Library | Pulsar topic |
|---|---|
$(for m in "${majors[@]}"; do echo "| \`package:teashop_orders/$m.dart\` | \`persistent://teashop/orders/events-$m\` |"; done)
MD

(
  cd "$stage"
  dart pub get
  dart run build_runner build
  rm -rf .dart_tool pubspec.lock
)

rm -rf "$out"
mkdir -p "$out"
archive="$(cd "$out" && pwd)/teashop_orders-dart-$version.tar.gz"
tar -czf "$archive" -C "$stage" .
echo "built teashop_orders $version (${majors[*]}): $archive"
tar -tzf "$archive" | sort
