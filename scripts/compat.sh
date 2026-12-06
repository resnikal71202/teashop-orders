#!/usr/bin/env bash
# Compatibility with the previous release (PLAN.md §4, job 7).
#
#   scripts/compat.sh [<tag>]     default: the last v* tag before HEAD
#
#   1. old wheel  reads the new fixtures   (consumers that did not upgrade)
#   2. new wheel  reads the old fixtures   (data written before this release)
# Plus, in Java: OrderEventSerializationTest checks the v1 bytes stay identical
# to release 1.0.x. Needs fixtures/ (./gradlew writeFixtures) and gh.
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
tag=${1:-$(git -C "$root" describe --tags --abbrev=0 --match 'v*' HEAD^ 2>/dev/null || true)}
if [[ -z "$tag" ]]; then echo "No previous release, nothing to compare."; exit 0; fi
[[ -d "$root/fixtures" ]] || { echo "fixtures/ missing: run ./gradlew writeFixtures" >&2; exit 1; }

work="$root/build/compat/$tag"
rm -rf "$work" && mkdir -p "$work/old" "$work/new"
version=${tag#v}
gh release download "$tag" --repo resnikal71202/teashop-orders --dir "$work/old" \
  --pattern "teashop_orders-$version-py3-none-any.whl" --pattern "fixtures-$tag.tar.gz"
tar -xzf "$work/old/fixtures-$tag.tar.gz" -C "$work/old"

"$root/scripts/build-python-dist.sh" 0.0.0+compat "$work/new"
new_wheel=$(ls "$work"/new/*.whl)
old_wheel="$work/old/teashop_orders-$version-py3-none-any.whl"
check="$root/xlang/python/compat.py"

echo "== $tag wheel reads the new fixtures"
uv run --no-project --python 3.12 --with "$old_wheel" \
  python -I "$check" "$root/fixtures" --allow-missing-majors
echo "== new wheel reads the $tag fixtures"
uv run --no-project --python 3.12 --with "$new_wheel" \
  python -I "$check" "$work/old/fixtures"
echo "compatible with $tag"
