#!/usr/bin/env python3
"""Generate on-device bitmap assets (icon + a pre-shaped Arabic sample strip).

The sample strip exists to settle one question on real hardware: does the phone's
own font render Arabic, or do we have to ship bitmaps? It is shaped here with
arabic-reshaper + python-bidi, which is the same pipeline the real glyph atlas
will use.
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont
import arabic_reshaper
from bidi.algorithm import get_display

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT_PATH = os.path.join(ROOT, "tools", "fonts", "Amiri-Regular.ttf")

BASMALA = "\u0628\u0633\u0645 \u0627\u0644\u0644\u0647 \u0627\u0644\u0631\u062d\u0645\u0646 \u0627\u0644\u0631\u062d\u064a\u0645"
FATIHA = "\u0627\u0644\u062d\u0645\u062f \u0644\u0644\u0647 \u0631\u0628 \u0627\u0644\u0639\u0627\u0644\u0645\u064a\u0646"
HARAKAT = "\u0645\u064f\u062d\u064e\u0645\u064e\u0651\u062f\u064c \u0643\u0650\u062a\u064e\u0627\u0628\u064b\u0627"

STRIP_WIDTH = 232
STRIP_SAMPLES = ((BASMALA, 24), (FATIHA, 21), (HARAKAT, 21))


def shape(text):
    return get_display(arabic_reshaper.reshape(text))


def build_icon(path):
    img = Image.new("RGB", (24, 24), (0, 102, 51))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([6, 2, 17, 21], radius=2, outline=(255, 255, 255))
    d.rectangle([9, 5, 14, 5], fill=(255, 255, 255))
    d.ellipse([10, 16, 13, 19], fill=(255, 255, 255))
    img.save(path, "PNG")
    return img.size


def build_strip(path):
    rows = []
    for text, size in STRIP_SAMPLES:
        font = ImageFont.truetype(FONT_PATH, size)
        visual = shape(text)
        box = font.getbbox(visual)
        rows.append((visual, font, box))

    pad = 3
    height = sum((box[3] - box[1]) + 7 for _, _, box in rows) + pad
    img = Image.new("RGBA", (STRIP_WIDTH, height), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    y = pad
    for visual, font, box in rows:
        width = box[2] - box[0]
        d.text((STRIP_WIDTH - 4 - width - box[0], y - box[1]), visual,
               font=font, fill=(255, 255, 255, 255))
        y += (box[3] - box[1]) + 7
    img.save(path, "PNG")
    return img.size


def main():
    app = sys.argv[1] if len(sys.argv) > 1 else "probe"
    res = os.path.join(ROOT, "apps", app, "res")
    os.makedirs(res, exist_ok=True)
    if not os.path.exists(FONT_PATH):
        print("missing font: %s (run tools/get-libs.sh)" % FONT_PATH)
        return 1

    icon = build_icon(os.path.join(res, "icon.png"))
    strip = build_strip(os.path.join(res, "arabic.png"))
    print("icon.png   %dx%d" % icon)
    print("arabic.png %dx%d" % strip)
    return 0


if __name__ == "__main__":
    sys.exit(main())
