# /// script
# requires-python = ">=3.12"
# dependencies = ["pyyaml>=6"]
# ///
"""Builds the static pub repository for GitHub Pages from the GitHub releases.


For every release with a ``teashop_orders-dart-<version>.tar.gz`` asset, the
version listing (``<site>/api/packages/teashop_orders``, pub repository spec v2)
gets an entry whose ``archive_url`` points to that asset, with its sha256 and
pubspec. pub needs nothing else to resolve and download the package: Pages only
serves the listing, the archives stay release assets.

being created in the same run (its asset is not listed by the API yet).
Releases are read with ``gh api`` (GH_TOKEN in CI).
"""

from __future__ import annotations

import argparse
import hashlib
import html
import io
import json
import re
import subprocess
import tarfile
import urllib.request
from pathlib import Path

import yaml

PACKAGE = "teashop_orders"
ASSET = re.compile(rf"^{PACKAGE}-dart-(?P<version>\d+\.\d+\.\d+)\.tar\.gz$")


def releases(repo: str) -> list[dict]:
    # gh from PATH with a fixed argv; repo comes from the workflow.
    argv = ["gh", "api", "--paginate", "--slurp", f"repos/{repo}/releases"]
    out = subprocess.run(argv, check=True, capture_output=True, text=True).stdout  # noqa: S603
    return [release for page in json.loads(out) for release in page]


def entry(version: str, url: str, data: bytes) -> dict:
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as tar:
        names = {name.removeprefix("./"): name for name in tar.getnames()}
        if "pubspec.yaml" not in names:
            raise SystemExit(f"{url}: no pubspec.yaml at the archive root")
        member = tar.extractfile(names["pubspec.yaml"])
        assert member is not None
        pubspec = yaml.safe_load(member.read())
    if str(pubspec.get("version")) != version:
        found = pubspec.get("version")
        raise SystemExit(f"{url}: pubspec version {found} != {version}")
    return {
        "version": version,
        "archive_url": url,
        "archive_sha256": hashlib.sha256(data).hexdigest(),
        "pubspec": pubspec,
    }


def key(version: str) -> tuple[int, ...]:
    return tuple(int(part) for part in version.split("."))


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("repo")
    parser.add_argument("site", type=Path)
    parser.add_argument("--base-url", default="")
    args = parser.parse_args()

    versions: dict[str, dict] = {}
    for release in releases(args.repo):
        if release.get("draft") or release.get("prerelease"):
            continue
        for asset in release.get("assets", []):
            match = ASSET.match(asset["name"])
            if not match:
                continue
            url = asset["browser_download_url"]
            with urllib.request.urlopen(url) as response:  # noqa: S310 (https from the API)
                data = response.read()
            versions[match["version"]] = entry(match["version"], url, data)
    if not versions:
        raise SystemExit("no Dart archives found")

    ordered = [versions[v] for v in sorted(versions, key=key)]
    listing = {"name": PACKAGE, "latest": ordered[-1], "versions": ordered}
    api = args.site / "api" / "packages"
    api.mkdir(parents=True, exist_ok=True)
    (api / PACKAGE).write_text(json.dumps(listing, indent=2) + "\n")
    (args.site / ".nojekyll").write_text("")

    latest = ordered[-1]["version"]
    rows = "\n".join(
        f"<tr><td>{html.escape(e['version'])}</td>"
        f'<td><a href="{html.escape(e["archive_url"])}">archive</a></td>'
        f"<td><code>{e['archive_sha256'][:16]}…</code></td></tr>"
        for e in reversed(ordered)
    )
    (args.site / "index.html").write_text(
        f"""<!doctype html>
<meta charset="utf-8">
<title>teashop_orders pub repository</title>
<h1>teashop_orders</h1>
<p>Static pub repository for the generated Dart package of
<a href="https://github.com/{html.escape(args.repo)}">{html.escape(args.repo)}</a>.
Archives are GitHub release assets.</p>
<pre>dependencies:
  teashop_orders:
    hosted: {html.escape(args.base_url or "&lt;this url&gt;")}
    version: ^{html.escape(latest)}</pre>
<table><tr><th>Version</th><th>Archive</th><th>sha256</th></tr>
{rows}
</table>
"""
    )
    print(f"{PACKAGE}: {', '.join(versions)} -> {api / PACKAGE}")


if __name__ == "__main__":
    main()
