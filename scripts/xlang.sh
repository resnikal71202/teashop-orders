#!/usr/bin/env bash
# Cross-language check: <lang> reads fixtures/ with its packaged code and writes
# the values back to build/xlang/<lang>/. Then run ./gradlew xlangTest.
#
#   scripts/xlang.sh <python|dart|ts>
#
# Needs fixtures/ (./gradlew writeFixtures). Builds the package first.
set -euo pipefail

lang=${1:?usage: xlang.sh <python|dart|ts>}
root=$(cd "$(dirname "$0")/.." && pwd)
out="$root/build/xlang/$lang"
[[ -d "$root/fixtures/v2" ]] || { echo "fixtures/v2 missing: run ./gradlew writeFixtures" >&2; exit 1; }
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
  ts)
    "$root/scripts/build-npm-package.sh" 0.0.0-xlang "$root/build/xlang-dist/ts"
    run="$root/build/xlang-ts"
    rm -rf "$run" && mkdir -p "$run"
    cp "$root/xlang/ts/xlang.ts" "$run/"
    echo '{ "private": true }' > "$run/package.json"
    (cd "$run" && npm install --silent --no-audit --no-fund --no-package-lock \
      "$root/build/xlang-dist/ts/teashop-orders-0.0.0-xlang.tgz")
    "$root/npm/node_modules/.bin/tsc" --noEmit --strict --module nodenext --target es2022 \
      --types node --typeRoots "$root/npm/node_modules/@types" "$run/xlang.ts"
    "$root/npm/node_modules/.bin/tsx" "$run/xlang.ts" "$root/fixtures" "$out"
    ;;
  *)
    echo "unknown language: $lang" >&2
    exit 2
    ;;
esac
