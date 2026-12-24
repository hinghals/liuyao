"""Rebuild the bundled Noto Sans SC subsets used by the chart page.

Usage (from the repo root):
    python tools/subset_chart_font.py <dir-with-original-otf-fonts>

The script scans the app/core Kotlin sources for every character the UI can
show, adds printable ASCII and common CJK punctuation, then writes two small
OFL-licensed fonts into app/src/main/res/font/.
"""
from __future__ import annotations

import sys
from pathlib import Path

from fontTools import subset

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "app" / "src" / "main" / "res" / "font"
PAIRS = [
    ("NotoSansSC-Regular.otf", "noto_sans_sc_regular.otf"),
    ("NotoSansSC-Medium.otf", "noto_sans_sc_medium.otf"),
    ("NotoSerifSC-SemiBold.otf", "noto_serif_sc.otf"),
]


def collect_characters() -> str:
    chars = {chr(i) for i in range(0x20, 0x7F)}
    chars.update("，。！？；：（）【】《》、·—…“”‘’　")
    for base in ("app/src/main/java", "core/src/main/kotlin"):
        for source in (ROOT / base).rglob("*.kt"):
            chars.update(c for c in source.read_text(encoding="utf-8") if ord(c) > 0x7F)
    return "".join(sorted(chars))


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: python tools/subset_chart_font.py <source-font-dir>")
    source_dir = Path(sys.argv[1])
    characters = collect_characters()
    (ROOT / "build" / "fonts").mkdir(parents=True, exist_ok=True)
    charset_log = ROOT / "build" / "fonts" / "chart_font_charset.txt"
    charset_log.write_text(characters, encoding="utf-8")
    print(f"characters: {len(characters)}")

    options = subset.Options()
    options.layout_features = ["*"]
    for source_name, output_name in PAIRS:
        source = source_dir / source_name
        target = OUT / output_name
        font = subset.load_font(str(source), options)
        subsetter = subset.Subsetter(options)
        subsetter.populate(unicodes=[ord(c) for c in characters])
        subsetter.subset(font)
        font.save(str(target))
        font.close()
        print(f"{target.name}: {target.stat().st_size:,} bytes")


if __name__ == "__main__":
    main()
