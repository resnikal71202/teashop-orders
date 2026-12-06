#!/usr/bin/env bash
# Builds the Python package teashop-orders (wheel + sdist) from the generated code.
#
#   scripts/build-python-dist.sh <version> <out-dir>
#
# <out-dir> receives teashop_orders-<version>-py3-none-any.whl and .tar.gz; the
# release workflow attaches both to the GitHub release.
# Each proto package teashop.orders.vN becomes the module teashop_orders.vN.
set -euo pipefail

version=${1:?version, e.g. 1.0.0}
out=${2:?output directory}
root=$(cd "$(dirname "$0")/.." && pwd)
gen="$root/build/generated/sources/fory/python"

rm -rf "$gen"
(cd "$root" && uv run --locked buf generate --template proto/buf.gen.yaml)

stage="$root/build/python-package"
rm -rf "$stage"
pkg="$stage/src/teashop_orders"
mkdir -p "$pkg"

modules=()
for f in "$gen"/teashop_orders_v*.py; do
  major=$(basename "$f" .py)
  major=${major#teashop_orders_}
  cp "$f" "$pkg/$major.py"
  modules+=("$major")
done
[[ ${#modules[@]} -gt 0 ]] || { echo "no generated modules in $gen" >&2; exit 1; }

pyfory=$(cd "$root" && uv run --locked python -c 'import importlib.metadata as m; print(m.version("fory-compiler"))')

cat > "$pkg/__init__.py" <<PY
"""Generated Fory types for the teashop.orders domain (teashop-orders $version).

Major versions: ${modules[*]}. Import them as e.g. \`from teashop_orders.v1 import OrderEvent\`.
"""

__version__ = "$version"
PY
touch "$pkg/py.typed"

cat > "$stage/pyproject.toml" <<TOML
[project]
name = "teashop-orders"
version = "$version"
description = "Generated Fory types for teashop.orders (${modules[*]})"
readme = "README.md"
requires-python = ">=3.10"
dependencies = [
    # Runtime matching the fory-compiler that generated this code.
    "pyfory==$pyfory",
]

[build-system]
requires = ["uv_build>=0.9,<1"]
build-backend = "uv_build"
TOML

cat > "$stage/README.md" <<MD
# teashop-orders (Python, generated)

Generated from \`teashop-orders\` $version. Attached to the GitHub release
\`v$version\` of resnikal71202/teashop-orders.

\`\`\`bash
uv add "teashop-orders @ https://github.com/resnikal71202/teashop-orders/releases/download/v$version/teashop_orders-$version-py3-none-any.whl"
\`\`\`

| Module | Pulsar topic |
|---|---|
$(for m in "${modules[@]}"; do echo "| \`teashop_orders.$m\` | \`persistent://teashop/orders/events-$m\` |"; done)
MD

rm -rf "$out"
mkdir -p "$out"
out=$(cd "$out" && pwd)
(cd "$stage" && uv build -q --out-dir "$out")
echo "built teashop-orders $version (${modules[*]}):"
ls -1 "$out"
