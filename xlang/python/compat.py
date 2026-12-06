"""Decodes every fixture with the installed teashop-orders wheel.

python compat.py <fixtures-dir> [--allow-missing-majors]

Each ``<fixtures-dir>/vN/<Message>.bin`` is read with ``teashop_orders.vN.<Message>``
and must survive decode → encode → decode unchanged. The compat job runs it
twice (scripts/compat.sh): the previous release's wheel on the new fixtures
(old consumers keep working) and the new wheel on the previous release's
fixtures (nothing that was readable stopped being readable). An old wheel does
not know majors added later, hence ``--allow-missing-majors`` for that run.
"""

from __future__ import annotations

import importlib
import sys
from pathlib import Path


def main(fixtures: Path, allow_missing: bool) -> int:
    import teashop_orders

    version = getattr(teashop_orders, "__version__", "?")
    checked = 0
    for major_dir in sorted(p for p in fixtures.iterdir() if p.is_dir()):
        major = major_dir.name
        try:
            module = importlib.import_module(f"teashop_orders.{major}")
        except ModuleNotFoundError:
            if allow_missing:
                print(f"  {major}: not in wheel {version}, skipped")
                continue
            print(f"FAIL {major}: wheel {version} cannot read it any more")
            return 1
        for path in sorted(major_dir.glob("*.bin")):
            cls = getattr(module, path.stem, None)
            if cls is None:
                print(f"FAIL {major}/{path.stem}: no such type in wheel {version}")
                return 1
            value = cls.from_bytes(path.read_bytes())
            again = cls.from_bytes(value.to_bytes())
            if again != value:
                print(f"FAIL {major}/{path.stem}: changed after re-encoding")
                return 1
            print(f"  ok {major}/{path.stem}")
            checked += 1
    if checked == 0:
        print("FAIL: nothing checked")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(Path(sys.argv[1]), "--allow-missing-majors" in sys.argv[2:]))
