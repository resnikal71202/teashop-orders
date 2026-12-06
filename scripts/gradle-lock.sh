#!/usr/bin/env bash
# Rewrites the Gradle lock state after a dependency change, like `uv lock`:
#
#   gradle.lockfile                   resolved versions of every configuration
#   buildscript-gradle.lockfile       plugin versions
#   gradle/verification-metadata.xml  sha256 of every artifact (incl. plugins,
#                                     google-java-format for Spotless)
#
#   scripts/gradle-lock.sh
#
# Review the diff before committing: new checksums are trusted as downloaded.
#
# Runs with an empty, temporary GRADLE_USER_HOME: with a warm cache Gradle reuses
# metadata it already has (e.g. a .pom) and never fetches what a fresh CI runner
# fetches (the .module next to it), so those checksums would be missing.
set -euo pipefail
cd "$(dirname "$0")/.."

GRADLE_USER_HOME=$(mktemp -d)
export GRADLE_USER_HOME
trap 'rm -rf "$GRADLE_USER_HOME"' EXIT

# Resolve every configuration (incl. the plugin classpath) and write the locks.
./gradlew --no-configuration-cache --dependency-verification lenient --write-locks resolveAndLockAll
# Checksums for everything a full build downloads. `help` alone would miss the
# artifacts that only compile, test, spotless and run resolve.
./gradlew --no-configuration-cache --write-verification-metadata sha256 \
  resolveAndLockAll build spotlessCheck writeFixtures -x test
# The cache decides whether Gradle reads a component's .pom or .module; record both.
uv run scripts/gradle-module-checksums.py gradle/verification-metadata.xml
