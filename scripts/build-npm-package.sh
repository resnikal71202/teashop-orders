#!/usr/bin/env bash
# Builds the npm package teashop-orders from the generated TypeScript.
#
#   scripts/build-npm-package.sh <version> <out-dir>
#
# <out-dir> receives teashop-orders-<version>.tgz (npm pack). The release attaches
# it to the GitHub release; consumers install it by URL:
#   npm install https://github.com/resnikal71202/teashop-orders/releases/download/v<version>/teashop-orders-<version>.tgz
#
# Layout: one entry point per major version, compiled to CommonJS with .d.ts
# (@apache-fory/core 1.7.8 is CommonJS only):
#   import { deserializeOrderEvent, OrderStatus } from "teashop-orders/v2";
set -euo pipefail

version=${1:?version, e.g. 1.1.0}
out=${2:?output directory}
root=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p "$out"
out=$(cd "$out" && pwd)
gen="$root/build/generated/sources/fory/ts"
stage="$root/build/npm-package"

(cd "$root/npm" && npm ci --silent --no-audit --no-fund)

rm -rf "$gen" "$stage"
mkdir -p "$stage/src"
majors=()
for dir in "$root"/proto/teashop/orders/v*/; do
  major=$(basename "$dir")
  (cd "$root" && uv run --locked buf generate --template proto/buf.gen.js.yaml \
    --path "proto/teashop/orders/$major" -o "$gen/$major")
  cp -R "$gen/$major" "$stage/src/$major"
  # Workaround (xlang/README.md): foryc 1.7.8 writes JS without reference
  # tracking for models without shared references; Java and Python always track
  # them and Java cannot read the result. Force ref tracking in the default
  # instances. Fails if foryc stops emitting this line, so the patch is revisited.
  for f in "$stage/src/$major"/*.ts; do
    grep -Eq '^const MODEL_NEEDS_REF = (true|false);$' "$f" \
      || { echo "$f: MODEL_NEEDS_REF line not found, recheck the ref workaround" >&2; exit 1; }
    sed -i.bak -E 's|^const MODEL_NEEDS_REF = false;$|const MODEL_NEEDS_REF = true; // teashop: Java/Python track references|' "$f"
    rm "$f.bak"
  done
  # One import per major version: re-export every generated module.
  index=$(for f in "$stage/src/$major"/*.ts; do
    echo "export * from './$(basename "$f" .ts)';"
  done)
  echo "$index" > "$stage/src/$major/index.ts"
  majors+=("$major")
done
[[ ${#majors[@]} -gt 0 ]] || { echo "no proto/teashop/orders/v*" >&2; exit 1; }

# Runtime matching the fory-compiler that generated this code.
fory=$(cd "$root" && uv run --locked python -c 'import importlib.metadata as m; print(m.version("fory-compiler"))')

exports=$(for m in "${majors[@]}"; do
  printf '    "./%s": { "types": "./dist/%s/index.d.ts", "default": "./dist/%s/index.js" },\n' "$m" "$m" "$m"
done | sed '$ s/,$//')

cat > "$stage/package.json" <<JSON
{
  "name": "teashop-orders",
  "version": "$version",
  "description": "Generated Fory types for teashop.orders (${majors[*]})",
  "license": "Apache-2.0",
  "repository": { "type": "git", "url": "git+https://github.com/resnikal71202/teashop-orders.git" },
  "files": ["dist", "src", "README.md"],
  "exports": {
$exports
  },
  "dependencies": {
    "@apache-fory/core": "$fory"
  }
}
JSON

cat > "$stage/tsconfig.json" <<'JSON'
{
  "compilerOptions": {
    "target": "ES2022",
    "module": "commonjs",
    "moduleResolution": "node10",
    "declaration": true,
    "sourceMap": true,
    "strict": true,
    "skipLibCheck": true,
    "esModuleInterop": true,
    "rootDir": "src",
    "outDir": "dist"
  },
  "include": ["src"]
}
JSON

cat > "$stage/README.md" <<MD
# teashop-orders (npm, generated)

Generated from \`teashop-orders\` $version with protoc-gen-fory (\`lang=javascript\`).
Attached to the GitHub release \`v$version\`.

\`\`\`ts
import { deserializeOrderEvent, OrderStatus } from "teashop-orders/v2";
\`\`\`

CommonJS with type declarations; bundlers (Vite, esbuild) convert it.
MD

ln -s "$root/npm/node_modules" "$stage/node_modules"
(cd "$stage" && ./node_modules/.bin/tsc -p tsconfig.json)
rm "$stage/node_modules"

(cd "$stage" && npm pack --silent --pack-destination "$out" >/dev/null)
echo "wrote $out/teashop-orders-$version.tgz"
