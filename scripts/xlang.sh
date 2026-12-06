#!/usr/bin/env bash
# Cross-language check: <lang> reads fixtures/ with its packaged code and writes
# the values back to build/xlang/<lang>/. Then run ./gradlew xlangTest.
#
#   scripts/xlang.sh <python|dart>
#
# Needs fixtures/ (./gradlew writeFixtures). Builds the package first.
set -euo pipefail

lang=${1:?usage: xlang.sh <python|dart>}
root=$(cd "$(dirname "$0")/.." && pwd)
out="$root/build/xlang/$lang"
[[ -d "$root/fixtures/v1" ]] || { echo "fixtures/v1 missing: run ./gradlew writeFixtures" >&2; exit 1; }
rm -rf "$out"

case "$lang" in
  python)
    "$root/scripts/build-python-dist.sh" 0.0.0+xlang "$root/build/xlang-dist/python"
    wheel=$(ls "$root"/build/xlang-dist/python/*.whl)
    uv run --no-project --python 3.12 --with "$wheel" \
      python -I "$root/xlang/python/xlang.py" "$root/fixtures" "$out"
    ;;
  dart)
    "$root/scripts/build-dart-package.sh" 0.0.0+xlang "$root/build/xlang-dist/dart"
    cd "$root/xlang/dart"
    dart pub get
    dart run bin/xlang.dart "$root/fixtures" "$out"
    ;;
  *)
    echo "unknown language: $lang" >&2
    exit 2
    ;;
esac
