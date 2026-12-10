#!/usr/bin/env python3
"""Check the VALUES NOVA gives to mpv options against the manual of the pinned mpv version.

verify_mpv_names.py proves that option and property names exist; this script covers what is
assigned to them. The host tests (MpvSettingsMapperTest.exportEveryPossibleOptionValue) write
every `option=value` pair the settings mapper and the engine config can produce, and each one is
checked here with a rule for its option. An option without a rule fails the check on purpose, so a
new setting cannot slip in unverified.

Usage: verify_mpv_values.py <doc dir> <export file> [<af.rst>] [<FFmpeg allfilters.c>]
  doc dir  holds options.rst and vo.rst (a file-name prefix such as DOCS_man_ is accepted)
  af.rst   optional: also checks that `lavfi=<filter>` uses the lavfi wrapper documented there
  allfilters.c  optional: libavfilter/allfilters.c of the pinned FFmpeg; the filter must exist
"""
import re
import sys
from pathlib import Path


def load(docdir, name):
    hits = [p for p in docdir.iterdir() if p.name == name or p.name.endswith("_" + name)]
    if not hits:
        sys.exit(f"missing {name} in {docdir}")
    return hits[0].read_text(errors="replace")


def split_blocks(doc):
    """option name -> (heading line, body text). A block runs to the next top-level ``--option``."""
    blocks, current = {}, None
    for line in doc.split("\n"):
        m = re.match(r"^``--(?:no-)?([\w-]+)(=[^`]*)?``", line)
        if m:
            current = m.group(1)
            blocks[current] = [line, []]
        elif current is not None:
            if re.match(r"^\S", line) and not line.startswith(".."):
                # a non-indented, non-directive line ends the block (section titles etc.)
                if re.match(r"^[=\-~^]+$", line):
                    current = None
                    continue
            blocks[current][1].append(line)
    return {k: (v[0], "\n".join(v[1])) for k, v in blocks.items()}


def header_enum(heading):
    m = re.search(r"=<([\w.\-]+(?:\|[\w.\-]+)+)>", heading)
    return set(m.group(1).split("|")) if m else None


def header_range(heading):
    m = re.search(r"=<(-?[\d.]+)\s*[-.]+\s*(-?[\d.]+)>", heading)
    return (float(m.group(1)), float(m.group(2))) if m else None


class Checker:
    def __init__(self, options_doc, vo_doc, af_doc, filters_c):
        self.blocks = split_blocks(options_doc)
        self.vo_doc = vo_doc
        self.af_doc = af_doc
        self.filters_c = filters_c
        self.errors = []
        self.count = 0

    def err(self, name, value, why):
        self.errors.append(f"{name}={value}: {why}")

    def word_in_body(self, name, value):
        body = self.blocks[name][1]
        return re.search(rf"(?<![\w.-])(?:``)?:?{re.escape(value)}:?(?:``)?(?![\w.-])", body) is not None

    def check(self, name, value):
        self.count += 1
        if name not in self.blocks:
            return self.err(name, value, "option not found in options.rst")
        heading, body = self.blocks[name]
        special = getattr(self, "rule_" + name.replace("-", "_"), None)
        if special:
            return special(name, value, heading, body)
        enum = header_enum(heading)
        if enum is not None:
            if value not in enum:
                self.err(name, value, f"not one of {sorted(enum)}")
            return
        rng = header_range(heading)
        if rng is not None:
            try:
                number = float(value)
            except ValueError:
                return self.err(name, value, "not a number")
            if not rng[0] <= number <= rng[1]:
                self.err(name, value, f"outside the documented range {rng}")
            return
        if "=" not in heading.split("``")[1]:  # plain flag such as --deband
            if value not in ("yes", "no"):
                self.err(name, value, "flag options take yes or no")
            return
        self.err(name, value, "no verification rule for this option; add one to tools/verify_mpv_values.py")

    # ---- options whose values are not a simple enum or range ----
    def rule_profile(self, name, value, heading, body):
        # Predefined profiles for vo=gpu are named in vo.rst ("``fast`` ... ``high-quality``").
        if not re.search(rf"``{re.escape(value)}``", self.vo_doc):
            self.err(name, value, "profile not named in vo.rst")

    def rule_vo(self, name, value, heading, body):
        if not re.search(rf"^``{re.escape(value)}``", self.vo_doc, re.M):
            self.err(name, value, "video output not documented in vo.rst")

    def rule_gpu_context(self, name, value, heading, body):
        if not self.word_in_body(name, value):
            self.err(name, value, "context not documented")

    def rule_opengl_es(self, name, value, heading, body):
        if value not in ("auto", "yes", "no") or not self.word_in_body(name, value):
            self.err(name, value, "not auto/yes/no")

    def rule_hwdec(self, name, value, heading, body):
        for token in value.split(","):
            if token in ("no", "auto", "auto-copy") and token in heading:
                continue
            if not re.search(rf"^\s*:{re.escape(token)}:", body, re.M):
                self.err(name, value, f"'{token}' is not a documented hwdec API")

    def rule_hwdec_codecs(self, name, value, heading, body):
        if not re.fullmatch(r"[a-z0-9_]+(,[a-z0-9_]+)*|all", value):
            self.err(name, value, "not a codec list")

    def rule_ao(self, name, value, heading, body):
        # The Android drivers are not in the manual; verify_mpv_names.py checks them in the sources.
        if not re.fullmatch(r"[a-z]+(,[a-z]+)*", value):
            self.err(name, value, "not a driver list")

    def rule_config_dir(self, name, value, heading, body):
        if not value.startswith("/"):
            self.err(name, value, "not an absolute path")

    rule_gpu_shader_cache_dir = rule_config_dir
    rule_icc_cache_dir = rule_config_dir

    def rule_demuxer_max_bytes(self, name, value, heading, body):
        if not value.isdigit() or int(value) <= 0:
            self.err(name, value, "not a positive byte count")

    rule_demuxer_max_back_bytes = rule_demuxer_max_bytes

    def rule_tone_mapping(self, name, value, heading, body):
        if not re.search(rf"^    {re.escape(value)}$", body, re.M):
            self.err(name, value, "not a listed tone-mapping algorithm")

    def rule_vd_lavc_skiploopfilter(self, name, value, heading, body):
        if not re.search(rf"^\s*:{re.escape(value)}:", body, re.M):
            self.err(name, value, "not a listed skip value")

    def rule_audio_channels(self, name, value, heading, body):
        # auto-safe and auto are keywords; anything else is a channel layout such as "stereo".
        if value in ("auto-safe", "auto"):
            if f"--audio-channels={value}" not in body and value not in heading:
                self.err(name, value, "keyword not documented")
        elif value not in ("stereo", "mono") or value not in body:
            self.err(name, value, "layout not mentioned in the docs")

    def rule_volume_max(self, name, value, heading, body):
        rng = header_range(heading)
        if rng is None or not rng[0] <= float(value) <= rng[1]:
            self.err(name, value, f"outside {rng}")

    def rule_sub_scale(self, name, value, heading, body):
        rng = header_range(heading)
        if rng is None or not rng[0] <= float(value) <= rng[1]:
            self.err(name, value, f"outside {rng}")

    rule_sub_pos = rule_sub_scale

    def rule_sub_outline_size(self, name, value, heading, body):
        if float(value) < 0:
            self.err(name, value, "negative size")

    rule_sub_shadow_offset = rule_sub_outline_size

    def rule_sub_color(self, name, value, heading, body):
        m = re.fullmatch(r"([\d.]+)/([\d.]+)/([\d.]+)(?:/([\d.]+))?", value)
        if not m or any(float(g) > 1.0 for g in m.groups() if g):
            self.err(name, value, "not in the documented r/g/b[/a] form with components 0.0 to 1.0")
        elif "r/g/b" not in body:
            self.err(name, value, "docs no longer describe the r/g/b form")

    def rule_sub_font(self, name, value, heading, body):
        # Font family names are resolved through fontconfig (our fonts.conf defines these aliases).
        if value not in ("sans-serif", "serif", "monospace"):
            self.err(name, value, "not one of the families defined in fonts.conf")

    def rule_alang(self, name, value, heading, body):
        if value and not re.fullmatch(r"[a-z]{2,3}(,[a-z]{2,3})*", value):
            self.err(name, value, "not a list of ISO 639 language codes")

    rule_slang = rule_alang

    def rule_af(self, name, value, heading, body):
        if value == "":
            return  # an empty filter list clears the chain
        m = re.fullmatch(r"lavfi=([a-z0-9_]+)", value)
        if not m:
            return self.err(name, value, "expected lavfi=<filter> or empty")
        if self.af_doc is not None and not re.search(r"^``lavfi=graph``", self.af_doc, re.M):
            self.err(name, value, "the lavfi audio filter is not documented in af.rst")
        if self.filters_c is not None and not re.search(rf"\bff_af_{re.escape(m.group(1))}\b", self.filters_c):
            self.err(name, value, "filter not present in FFmpeg's allfilters.c")


def main():
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    docdir = Path(sys.argv[1])
    pairs = [l.rstrip("\n") for l in Path(sys.argv[2]).read_text().splitlines() if l.strip()]
    af_doc = Path(sys.argv[3]).read_text(errors="replace") if len(sys.argv) > 3 else None
    filters_c = Path(sys.argv[4]).read_text(errors="replace") if len(sys.argv) > 4 else None
    checker = Checker(load(docdir, "options.rst"), load(docdir, "vo.rst"), af_doc, filters_c)
    for line in pairs:
        name, _, value = line.partition("=")
        checker.check(name, value)
    if checker.errors:
        print("value check FAILED:")
        for e in checker.errors:
            print("  -", e)
        sys.exit(1)
    print(f"value check OK ({checker.count} option=value pairs)")


if __name__ == "__main__":
    main()
