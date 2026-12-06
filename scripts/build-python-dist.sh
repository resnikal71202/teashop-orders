#!/usr/bin/env bash
# Assembles the Python artifact for the dist/python branch and checks it builds.
#
#   scripts/build-python-dist.sh <version> <out-dir>
#
# Layout of <out-dir> (= root of the dist/python branch):
#   pyproject.toml  README.md  src/teashop_orders/{__init__,v1,...}.py  py.typed
# Each proto package teashop.orders.vN becomes the module teashop_orders.vN.
set -euo pipefail

version=${1:?version, e.g. 1.0.0}
out=${2:?output directory}
root=$(cd "$(dirname "$0")/.." && pwd)
gen="$root/build/generated/sources/fory/python"

rm -rf "$gen"
(cd "$root" && uv run --locked buf generate --template proto/buf.gen.yaml)

rm -rf "$out"
pkg="$out/src/teashop_orders"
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

cat > "$out/pyproject.toml" <<TOML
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

cat > "$out/README.md" <<MD
# teashop-orders (Python, generated)

Generated from \`teashop-orders\` $version. Do not edit; this branch is rewritten
on every release.

\`\`\`bash
uv add "teashop-orders @ git+https://github.com/resnikal71202/teashop-orders@python-v$version"
\`\`\`

| Module | Pulsar topic |
|---|---|
$(for m in "${modules[@]}"; do echo "| \`teashop_orders.$m\` | \`persistent://teashop/orders/events-$m\` |"; done)
MD

(cd "$out" && uv build -q --out-dir dist && rm -rf dist)
echo "built teashop-orders $version (${modules[*]}) in $out"
