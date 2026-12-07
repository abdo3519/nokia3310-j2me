#!/usr/bin/env python3
"""Generate on-device bitmap assets (icon + a pre-shaped Arabic sample strip).

Rendering path
--------------
Preferred: Pillow built with libraqm, which gives real HarfBuzz shaping, GPOS
mark positioning and the Unicode bidi algorithm. All CI wheels have it.

Fallback: arabic-reshaper + python-bidi, for hosts whose Pillow lacks raqm
(typical for a hand-built Pillow). Shaping is cruder but still usable.

The sample strip exists to settle one question on real hardware: does the
phone's own font draw Arabic, or must we ship bitmaps? It is rendered by the
same pipeline the real glyph atlas will use.
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont, features

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT_PATH = os.path.join(ROOT, "tools", "fonts", "Amiri-Regular.ttf")

BASMALA = "\u0628\u0633\u0645 \u0627\u0644\u0644\u0647 \u0627\u0644\u0631\u062d\u0645\u0646 \u0627\u0644\u0631\u062d\u064a\u0645"
FATIHA = "\u0627\u0644\u062d\u0645\u062f \u0644\u0644\u0647 \u0631\u0628 \u0627\u0644\u0639\u0627\u0644\u0645\u064a\u0646"
MARKS = "\u0645\u064f\u062d\u064e\u0645\u064e\u0651\u062f\u064c \u0643\u0650\u062a\u064e\u0627\u0628\u064b\u0627"

STRIP_WIDTH = 232
SAMPLES = ((BASMALA, 22), (FATIHA, 19), (MARKS, 19))
GAP = 5

HAS_RAQM = features.check("raqm")


def font_at(size):
    if HAS_RAQM:
        return ImageFont.truetype(FONT_PATH, size, layout_engine=ImageFont.Layout.RAQM)
    return ImageFont.truetype(FONT_PATH, size)


def visual(text):
    """Fallback shaping only: reshape to presentation forms, then reorder to visual LTR."""
    import arabic_reshaper
    from bidi.algorithm import get_display
    config = {"delete_harakat": False, "support_ligatures": True}
    reshaped = arabic_reshaper.reshape(text, configuration=config)
    return get_display(reshaped, base_dir="R")


def render_line(text, size):
    """Render one line on a scratch canvas and crop to its ink box."""
    font = font_at(size)
    scratch = Image.new("RGBA", (420, size * 3), (0, 0, 0, 0))
    draw = ImageDraw.Draw(scratch)
    if HAS_RAQM:
        draw.text((10, 8), text, font=font, fill=(255, 255, 255, 255),
                  direction="rtl", language="ar")
    else:
        draw.text((10, 8), visual(text), font=font, fill=(255, 255, 255, 255))
    box = scratch.getbbox()
    if box is None:
        raise SystemExit("empty render for: %r" % text)
    return scratch.crop(box)


def build_strip(path):
    limit = STRIP_WIDTH - 8
    rows = [render_line(text, size) for text, size in SAMPLES]
    fitted = []
    for row in rows:
        if row.width > limit:
            scale = float(limit) / row.width
            row = row.resize((limit, max(1, int(row.height * scale))), Image.LANCZOS)
        fitted.append(row)
    rows = fitted
    height = sum(row.height for row in rows) + GAP * (len(rows) + 1)
    img = Image.new("RGBA", (STRIP_WIDTH, height), (0, 0, 0, 0))
    y = GAP
    for row in rows:
        x = STRIP_WIDTH - 4 - row.width
        img.alpha_composite(row, (max(0, x), y))
        y += row.height + GAP
    img.save(path, "PNG")
    return img.size


def build_icon(path):
    img = Image.new("RGB", (24, 24), (0, 102, 51))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([6, 2, 17, 21], radius=2, outline=(255, 255, 255))
    d.rectangle([9, 5, 14, 5], fill=(255, 255, 255))
    d.ellipse([10, 16, 13, 19], fill=(255, 255, 255))
    img.save(path, "PNG")
    return img.size


def main():
    app = sys.argv[1] if len(sys.argv) > 1 else "probe"
    res = os.path.join(ROOT, "apps", app, "res")
    os.makedirs(res, exist_ok=True)
    if not os.path.exists(FONT_PATH):
        print("missing font: %s (run tools/get-libs.sh)" % FONT_PATH)
        return 1

    print("shaping engine: %s" % ("raqm (harfbuzz)" if HAS_RAQM else "arabic-reshaper fallback"))
    icon = build_icon(os.path.join(res, "icon.png"))
    print("icon.png   %dx%d" % icon)
    if app == "probe":
        strip = build_strip(os.path.join(res, "arabic.png"))
        print("arabic.png %dx%d" % strip)
    return 0


if __name__ == "__main__":
    sys.exit(main())
