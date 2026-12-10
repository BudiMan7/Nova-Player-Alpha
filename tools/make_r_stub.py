#!/usr/bin/env python3
"""Writes a Kotlin stub of the generated R class from app/src/main/res (names only), plus a BuildConfig stub.

Used by tools/typecheck_android.sh so that a typo such as R.drawable.ic_pley is found without Gradle.
usage: make_r_stub.py <res-dir> <output.kt>
"""
import re
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

res = Path(sys.argv[1])
out = Path(sys.argv[2])
groups: dict[str, set[str]] = {"drawable": set(), "mipmap": set(), "string": set(), "color": set(), "style": set()}

for d in res.iterdir():
    if not d.is_dir():
        continue
    kind = d.name.split("-")[0]
    if kind in ("drawable", "mipmap"):
        for f in d.iterdir():
            groups[kind].add(f.stem)
    elif kind == "values":
        for f in d.glob("*.xml"):
            for el in ET.parse(f).getroot():
                name = el.get("name")
                if not name:
                    continue
                tag = el.tag
                if tag in ("string", "color", "style"):
                    groups[tag].add(name.replace(".", "_"))

# Names that Gradle adds from build types (resValue) and are not in values/*.xml.
groups["string"].add("app_name")

lines = ["package app.nova.player", "", "object R {"]
n = 1
for kind, names in groups.items():
    lines.append(f"    object {kind} {{")
    for name in sorted(names):
        if not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", name):
            raise SystemExit(f"bad resource name: {name}")
        lines.append(f"        const val {name} = {n}")
        n += 1
    lines.append("    }")
lines += ["}", "", "object BuildConfig {", '    const val VERSION_NAME = "0.0.0"', "}", ""]
out.write_text("\n".join(lines))
print(f"R stub: {n - 1} names")
