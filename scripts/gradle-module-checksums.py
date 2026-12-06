# /// script
# requires-python = ">=3.12"
# ///
"""Adds sha256 entries for Gradle module metadata (.module) next to .pom entries.

    uv run scripts/gradle-module-checksums.py gradle/verification-metadata.xml

Gradle reads either the .pom or the .module of a component, depending on what
is already in its cache. A fresh resolution may fetch only the .pom while a
warm cache (e.g. a CI cache from earlier runs) serves the .module, which then
fails verification. For every component that has only a .pom entry, this
downloads the .module from Maven Central (if published) and records its sha256.
"""

from __future__ import annotations

import hashlib
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

CENTRAL = "https://repo.maven.apache.org/maven2"
COMPONENT = re.compile(
    r'(<component group="(?P<g>[^"]+)" name="(?P<n>[^"]+)" version="(?P<v>[^"]+)">)'
    r"(?P<body>.*?)(</component>)",
    re.S,
)


def module_sha256(group: str, name: str, version: str) -> str | None:
    url = (
        f"{CENTRAL}/{group.replace('.', '/')}/{name}/{version}/{name}-{version}.module"
    )
    try:
        with urllib.request.urlopen(url) as response:  # noqa: S310 (fixed https host)
            return hashlib.sha256(response.read()).hexdigest()
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return None
        raise


def main(path: Path) -> None:
    text = path.read_text()
    added = []

    def fill(match: re.Match[str]) -> str:
        g, n, v, body = match["g"], match["n"], match["v"], match["body"]
        module = f"{n}-{v}.module"
        if f'name="{module}"' in body or f'name="{n}-{v}.pom"' not in body:
            return match.group(0)
        sha = module_sha256(g, n, v)
        if sha is None:
            return match.group(0)
        added.append(f"{g}:{n}:{v}")
        origin = "Maven Central (scripts/gradle-module-checksums.py)"
        entry = (
            f'         <artifact name="{module}">\n'
            f'            <sha256 value="{sha}" origin="{origin}"/>\n'
            f"         </artifact>\n      "
        )
        return f"{match.group(1)}{body.rstrip(' ')}{entry}</component>"

    path.write_text(COMPONENT.sub(fill, text))
    print(f"added .module checksums: {', '.join(added) or 'none'}")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
