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
set -euo pipefail
cd "$(dirname "$0")/.."

# Resolve every configuration (incl. the plugin classpath) and write the locks.
./gradlew --no-configuration-cache --write-locks resolveAndLockAll
# Checksums for everything a full build downloads. `help` alone would miss the
# artifacts that only compile, test, spotless and run resolve.
./gradlew --no-configuration-cache --write-verification-metadata sha256 \
  resolveAndLockAll build spotlessCheck writeFixtures -x test
