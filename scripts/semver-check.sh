#!/usr/bin/env bash
# SemVer bump the schema change since the last release needs (README.md, "Versioning").
#
#   scripts/semver-check.sh            fails on forbidden changes, prints the bump
#   scripts/semver-check.sh <version>  also fails if <version> is too low (release tag)
#
# With <version>, HEAD may already carry its tag, so the last release is looked
# up from HEAD^.
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"
to=${1:-}
last=$(git describe --tags --abbrev=0 --match 'v*' "HEAD${to:+^}" 2>/dev/null || true)
if [[ -z "$last" ]]; then echo "No previous release, nothing to compare."; exit 0; fi

work=build/semver
mkdir -p "$work"
uv run --locked buf build ".git#tag=$last,subdir=proto" -o "$work/old.binpb"
uv run --locked buf build proto -o "$work/new.binpb"
echo "Schema changes since $last:"
uv run --locked fory-semver-check "$work/old.binpb" "$work/new.binpb" --from "$last" ${to:+--to "$to"}
