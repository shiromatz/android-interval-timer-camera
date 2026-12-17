"""Builds the Zen Maru Gothic files in app/src/main/res/font from the original TTFs.

Usage: python scripts/subset-fonts.py <folder with ZenMaruGothic-{Medium,Bold,Black}.ttf>
Needs fonttools. Originals: https://github.com/google/fonts/tree/main/ofl/zenmarugothic

Keeps Latin, kana, and the JIS level 1 kanji; Android draws any other character with a system font.
The line box is also moved so that digits and kanji sit in its middle. In the original, they sit low,
which shows in buttons and number boxes.
"""
import pathlib
import sys

from fontTools import subset
from fontTools.ttLib import TTFont

source = pathlib.Path(sys.argv[1])
target = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/res/font"


def jis_rows(first, last):
    for row in range(first, last + 1):
        for cell in range(1, 95):
            try:
                yield ord(bytes([0xA0 + row, 0xA0 + cell]).decode("euc_jp"))
            except UnicodeDecodeError:
                pass


characters = set(range(0x20, 0x7F)) | set(range(0xA0, 0x180)) | set(range(0x2010, 0x2040))
characters |= set(jis_rows(1, 8)) | set(jis_rows(16, 47))
characters |= {0x2212, 0xFF5E, 0x301C}

for weight in ("Medium", "Bold", "Black"):
    font = TTFont(source / f"ZenMaruGothic-{weight}.ttf")
    options = subset.Options(layout_features=["kern", "palt"], hinting=False, notdef_outline=True)
    tool = subset.Subsetter(options)
    tool.populate(unicodes=characters)
    tool.subset(font)

    units = font["head"].unitsPerEm
    height = font["hhea"].ascent - font["hhea"].descent
    middle = round(units * 0.365)
    ascent, descent = middle + height // 2, middle - height // 2
    font["hhea"].ascent, font["hhea"].descent, font["hhea"].lineGap = ascent, descent, 0
    font["OS/2"].sTypoAscender, font["OS/2"].sTypoDescender, font["OS/2"].sTypoLineGap = ascent, descent, 0
    font["OS/2"].usWinAscent, font["OS/2"].usWinDescent = ascent, -descent
    path = target / f"zen_maru_gothic_{weight.lower()}.ttf"
    font.save(path)
    print(path.name, path.stat().st_size)
