# /// script
# requires-python = ">=3.12"
# ///
"""Records both metadata files (.pom and .module) of every verified component.

    uv run scripts/gradle-module-checksums.py gradle/verification-metadata.xml

Gradle reads either the .pom or the .module of a component, depending on what
is already in its cache. --write-verification-metadata only records the one it
read, so a runner with a different cache (e.g. GitHub's restored Gradle cache)
fails verification on the other. For every component that has one of the two,
this downloads the missing one (Maven Central, then the Gradle Plugin Portal)
and records its sha256. Files that are not published are skipped.
"""

from __future__ import annotations

import hashlib
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

REPOSITORIES = (
    "https://repo.maven.apache.org/maven2",
    "https://plugins.gradle.org/m2",
)
COMPONENT = re.compile(
    r'(<component group="(?P<g>[^"]+)" name="(?P<n>[^"]+)" version="(?P<v>[^"]+)">)'
    r"(?P<body>.*?)(</component>)",
    re.S,
)
ORIGIN = "Downloaded by scripts/gradle-module-checksums.py"


def sha256_of(group: str, name: str, version: str, file: str) -> str | None:
    path = f"{group.replace('.', '/')}/{name}/{version}/{file}"
    for repo in REPOSITORIES:
        try:
            with urllib.request.urlopen(f"{repo}/{path}") as response:  # noqa: S310
                return hashlib.sha256(response.read()).hexdigest()
        except urllib.error.HTTPError as error:
            if error.code != 404:
                raise
    return None


def main(path: Path) -> None:
    text = path.read_text()
    added: list[str] = []

    def fill(match: re.Match[str]) -> str:
        g, n, v, body = match["g"], match["n"], match["v"], match["body"]
        files = [f"{n}-{v}.pom", f"{n}-{v}.module"]
        present = [f for f in files if f'name="{f}"' in body]
        if not present:
            return match.group(0)
        entries = ""
        for file in files:
            if file in present:
                continue
            sha = sha256_of(g, n, v, file)
            if sha is None:
                continue
            added.append(f"{g}:{file}")
            entries += (
                f'         <artifact name="{file}">\n'
                f'            <sha256 value="{sha}" origin="{ORIGIN}"/>\n'
                f"         </artifact>\n"
            )
        if not entries:
            return match.group(0)
        return f"{match.group(1)}{body.rstrip(' ')}{entries}      </component>"

    path.write_text(COMPONENT.sub(fill, text))
    print(f"added {len(added)} metadata checksums: {', '.join(added) or 'none'}")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
