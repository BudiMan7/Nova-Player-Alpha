#!/usr/bin/env python3
"""Check that every mpv option / property / command name in MpvNames.kt exists in the manual
of the pinned mpv version, so that no name is invented.

Usage: verify_mpv_names.py <doc dir> <mpv source dir>
  doc dir         holds input.rst options.rst vo.rst (doc/man/ of the mpv tag in depinfo.sh;
                  a file-name prefix such as DOCS_man_ is accepted)
  mpv source dir  searched for audio/out/ao_<name>.c: the manual does not list the Android audio
                  drivers, so their names are taken from the `.name = "..."` in the source.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
NAMES = ROOT / "app/src/main/java/app/nova/player/mpv/MpvNames.kt"
CONFIG = ROOT / "app/src/main/java/app/nova/player/mpv/MpvEngineConfig.kt"

FILES = {"input": "input.rst", "options": "options.rst", "vo": "vo.rst"}


def load(docdir):
    out = {}
    for key, name in FILES.items():
        hits = [p for p in docdir.iterdir() if p.name == name or p.name.endswith("_" + name)]
        if not hits:
            sys.exit(f"missing doc file for {key} ({name}) in {docdir}")
        out[key] = hits[0].read_text(errors="replace")
    return out


def kotlin_objects(text):
    objs = {}
    for m in re.finditer(r"object\s+(\w+)\s*\{(.*?)^\}", text, re.S | re.M):
        objs[m.group(1)] = re.findall(r'const val (\w+) = "([^"]+)"', m.group(2))
    return objs


def has_option(doc, name):
    # Flag options are documented either as --name or, when "yes" is the default, as --no-name.
    return re.search(rf"^``--(no-)?{re.escape(name)}(=|``)", doc, re.M) is not None


def has_property(doc, options_doc, name):
    # "You can access (almost) all options as properties" (input.rst), so an option counts too.
    if has_option(options_doc, name):
        return True
    if "/" in name:
        # track-list/count is documented verbatim; current-tracks/video/codec as current-tracks/...
        if re.search(rf"^\s*``{re.escape(name)}``", doc, re.M):
            return True
        first = name.split("/")[0]
        return re.search(rf"^``{re.escape(first)}/\.\.\.``", doc, re.M) is not None
    # Entries are "``name``" or a combined "``dwidth``, ``dheight``" heading.
    return re.search(rf"^(``[\w/-]+``, )*``{re.escape(name)}``(, ``[\w/-]+``)*(\s+\(\w+\))?\s*$", doc, re.M) is not None


def has_ao_source(srcdir, name):
    for path in srcdir.rglob(f"*ao_{name}.c"):
        if re.search(rf'\.name\s*=\s*"{re.escape(name)}"', path.read_text(errors="replace")):
            return True
    return False


def has_command(doc, name):
    return re.search(rf"^``{re.escape(name)}[ `]", doc, re.M) is not None


def main():
    docs = load(Path(sys.argv[1]))
    objs = kotlin_objects(NAMES.read_text())
    errors, checked = [], 0
    for _, name in objs.get("MpvOpt", []):
        checked += 1
        if not has_option(docs["options"], name):
            errors.append(f"option --{name} not in options.rst")
    for _, name in objs.get("MpvProp", []):
        checked += 1
        if not has_property(docs["input"], docs["options"], name):
            errors.append(f"property {name} not in input.rst")
    for _, name in objs.get("MpvTrackField", []):
        checked += 1
        if not re.search(rf"``track-list/N/{re.escape(name)}``", docs["input"]):
            errors.append(f"track field track-list/N/{name} not in input.rst")
    for _, name in objs.get("MpvCmd", []):
        checked += 1
        if not has_command(docs["input"], name):
            errors.append(f"command {name} not in input.rst")

    # values used in MpvEngineConfig that are names of drivers
    srcdir = Path(sys.argv[2])
    for name in ("audiotrack", "opensles"):
        checked += 1
        if not has_ao_source(srcdir, name):
            errors.append(f"audio driver '{name}' not found in mpv sources")
    for value, where, doc in [
        ("gpu", "vo", docs["vo"]),
        ("mediacodec", "hwdec", docs["options"]),
        ("mediacodec-copy", "hwdec", docs["options"]),
        ("android", "gpu-context", docs["options"]),
    ]:
        checked += 1
        if not re.search(rf"``{re.escape(value)}``|^\s*:?{re.escape(value)}:?\s", doc, re.M):
            errors.append(f"value '{value}' for {where} not found in docs")
    if errors:
        print("name check FAILED:")
        for e in errors:
            print("  -", e)
        sys.exit(1)
    print(f"name check OK ({checked} names/values)")


if __name__ == "__main__":
    main()
