#!/usr/bin/env python3
"""Build the bitmap glyph atlas the reader draws with.

Why bitmaps: MIDP has no text shaping and no bidi, and relying on the handset
font would leave the Quran unshaped. So every drawable cluster (a shaped base
letter plus its harakat) is rasterised here and shipped as pixels.

Why per cluster rather than per letter: the corpus has 1200 distinct clusters
but only ~250 distinct letter shapes, and clusters let the harakat sit where the
font designer put them instead of being nudged into place at runtime. The atlas
still comes out around 100 KB.

Mark placement uses Amiri's own GPOS anchors (mark / mkmk lookups), read with
fontTools. That is the same data HarfBuzz would use, so what this generates is
what a desktop renderer would show -- no eye-balled offsets. FreeType is only
asked to draw one glyph at a time, which needs no shaping engine at all.

Output layout (big-endian, matches ar.BitmapFont):
    "GLF1" | version u8 | em u8 | ascent u8 | lineHeight u8
           | above u8 | below u8 | count u16 | bits u8 | pad u8
    count x { key u64 | w u8 | h u8 | dx i8 | dy i8 | advance u8 }
    pixel blob, `bits` per pixel, row major, one continuous stream
"""
import argparse
import os
import struct
import sys

from fontTools.ttLib import TTFont
from PIL import Image, ImageChops, ImageFont

import gen_forms

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT_PATH = os.path.join(ROOT, "tools", "fonts", "Amiri-Regular.ttf")
MARK_BASE = 0x0600      # marks live at 0x0600..0x06FF, so one byte suffices
SUPERSAMPLE = 4         # render big, shrink once: much better antialiasing
CANVAS = (420, 560)     # supersampled scratch canvas (wide enough for lam-alef + stacked marks)
ORIGIN = (200, 400)     # baseline origin inside the scratch canvas
MAX_MARKS = 4


def cluster_key(glyph, marks):
    key = glyph << 36
    key |= min(len(marks), MAX_MARKS) << 32
    for i, mark in enumerate(marks[:MAX_MARKS]):
        key |= ((ord(mark) - MARK_BASE) & 0xFF) << (24 - 8 * i)
    return key


class Font(object):
    """Amiri via fontTools (metrics, cmap, GPOS anchors)."""

    def __init__(self, path):
        self.tt = TTFont(path, lazy=True)
        self.upem = self.tt["head"].unitsPerEm
        self.cmap = self.tt.getBestCmap()
        self.advance_units = dict((name, width) for name, (width, _) in
                                  self.tt["hmtx"].metrics.items())
        self.mark_base = {}
        self.mark_mark = {}
        self.anchored = set()          # glyphs the font actually positions marks on
        self.shaped = {}               # presentation form -> the glyph GSUB makes
        self.ligature_lam = {}         # lam-alef form -> the lam glyph it starts with
        self._read_gpos()
        self._read_shaping()

    def _read_gpos(self):
        if "GPOS" not in self.tt:
            return
        for lookup in self.tt["GPOS"].table.LookupList.Lookup:
            if lookup.LookupType == 4:
                for sub in lookup.SubTable:
                    if hasattr(sub, "BaseCoverage"):
                        self.anchored |= set(sub.BaseCoverage.glyphs)
                    self._read_mark_base(sub)
            elif lookup.LookupType == 6:
                for sub in lookup.SubTable:
                    self._read_mark_mark(sub)

    def _read_shaping(self):
        """Learn which glyph carries each presentation form's anchors.

        Amiri names its contextual glyphs `glyphNNNNN`; the compatibility code
        points in U+FB50..U+FEFF are separate glyphs that share the outline but
        carry no GPOS anchors at all, so attaching marks through them silently
        loses positioning. Resolving each form through GSUB gives the glyph the
        font was designed to put marks on.
        """
        gsub = self.tt["GSUB"].table
        letters, lam_alef = gen_forms.collect()

        def substitute(glyphs, tag):
            for record in gsub.FeatureList.FeatureRecord:
                if record.FeatureTag != tag:
                    continue
                for index in record.Feature.LookupListIndex:
                    lookup = gsub.LookupList.Lookup[index]
                    for sub in lookup.SubTable:
                        mapping = getattr(sub, "mapping", None)
                        if not mapping:
                            continue
                        out = []
                        for glyph in glyphs:
                            target = mapping.get(glyph)
                            if isinstance(target, list):
                                out.extend(target)
                            elif target:
                                out.append(target)
                            else:
                                out.append(glyph)
                        glyphs = out
            return glyphs

        for base, forms in letters.items():
            nominal = self.cmap.get(base)
            if nominal is None:
                continue
            for form, codepoint in forms.items():
                if form == "isolated":
                    self.shaped[codepoint] = nominal
                    continue
                result = substitute([nominal], form)
                if len(result) == 1:
                    self.shaped[codepoint] = result[0]

        # A lam-alef ligature is drawn from the lam's pen origin, so the lam's
        # own anchors describe where a haraka belongs on it.
        lam = self.cmap.get(0x0644)
        for alef, forms in lam_alef.items():
            for form, codepoint in forms.items():
                if form == "isolated":
                    self.ligature_lam[codepoint] = lam
                    continue
                result = substitute([lam], form)
                if len(result) == 1:
                    self.ligature_lam[codepoint] = result[0]

    def anchor_source(self, char):
        """The glyph whose anchors position marks on `char`, or None."""
        name = self.cmap.get(ord(char))
        if name in self.anchored:
            return name
        # U+FC43 and friends are lam-alef in the presentation forms-A block.
        if ord(char) in self.ligature_lam:
            return self.ligature_lam[ord(char)]
        shaped = self.shaped.get(ord(char))
        if shaped in self.anchored:
            return shaped
        return None

    def mark_offset(self, base_char, mark_char):
        """Anchor delta from a mark's origin to its place on the base, or None."""
        mark = self.cmap.get(ord(mark_char))
        if mark is None:
            return None
        source = self.anchor_source(base_char)
        if source is None:
            return None
        return self.mark_base.get((source, mark))

    def _read_mark_base(self, sub):
        if not hasattr(sub, "BaseCoverage"):
            return
        # Coverage lists pair with the record arrays by index; the records carry
        # no glyph name of their own.
        marks = {}
        for name, record in zip(sub.MarkCoverage.glyphs, sub.MarkArray.MarkRecord):
            marks[name] = (record.Class, record.MarkAnchor)
        for name, record in zip(sub.BaseCoverage.glyphs, sub.BaseArray.BaseRecord):
            anchors = record.BaseAnchor
            for mark, (mark_class, mark_anchor) in marks.items():
                anchor = anchors[mark_class] if mark_class < len(anchors) else None
                if anchor is None or mark_anchor is None:
                    continue
                self.mark_base[(name, mark)] = (
                    anchor.XCoordinate - mark_anchor.XCoordinate,
                    anchor.YCoordinate - mark_anchor.YCoordinate)

    def _read_mark_mark(self, sub):
        if not hasattr(sub, "Mark1Coverage"):
            return
        firsts = {}
        for name, record in zip(sub.Mark1Coverage.glyphs, sub.Mark1Array.MarkRecord):
            firsts[name] = record
        seconds = list(zip(sub.Mark2Coverage.glyphs, sub.Mark2Array.Mark2Record))
        for first, record in firsts.items():
            for second, target in seconds:
                anchor = target.Mark2Anchor
                anchor = anchor[record.Class] if record.Class < len(anchor) else None
                if anchor is None or record.MarkAnchor is None:
                    continue
                self.mark_mark[(first, second)] = (
                    record.MarkAnchor.XCoordinate - anchor.XCoordinate,
                    record.MarkAnchor.YCoordinate - anchor.YCoordinate)

    def glyph(self, char):
        return self.cmap.get(ord(char))

    def advance(self, glyph_name, em):
        units = self.advance_units.get(glyph_name, 0)
        return int(round(units * em / float(self.upem)))


class Rasteriser(object):
    def __init__(self, path, em):
        self.em = em
        self.size = em * SUPERSAMPLE
        self.font = ImageFont.truetype(path, self.size)
        # Pillow measures a glyph's box from the top of the ascent line, not
        # from the baseline, so every offset has to be shifted by one ascent.
        self.ascent = self.font.getmetrics()[0]

    def ink(self, char):
        """Bitmap of one glyph plus its offset from the pen origin, in SS px."""
        bbox = self.font.getbbox(char)
        mask = self.font.getmask(char, mode="L")
        image = Image.frombytes("L", mask.size, bytes(mask))
        return image, bbox[0], bbox[1] - self.ascent


def compose(font, raster, base_char, mark_chars):
    canvas = Image.new("L", CANVAS, 0)
    ox, oy = ORIGIN
    image, x, y = raster.ink(base_char)
    _paste(canvas, image, ox + x, oy + y)

    previous = None
    for mark in mark_chars:
        mark_name = font.glyph(mark)
        delta = None
        if previous is None:
            delta = font.mark_offset(base_char, mark)
        elif mark_name:
            delta = font.mark_mark.get((previous, mark_name))
        if delta is None:
            delta = _fallback_anchor(font, raster, base_char, mark)
        dx = delta[0] * raster.size / float(font.upem)
        dy = -delta[1] * raster.size / float(font.upem)
        image, x, y = raster.ink(mark)
        _paste(canvas, image, int(round(ox + dx + x)), int(round(oy + dy + y)))
        previous = mark_name
    return canvas


def _paste(canvas, image, x, y):
    if image.width <= 0 or image.height <= 0:
        return  # a glyph with no ink, e.g. the space character
    box = (x, y, x + image.width, y + image.height)
    if box[0] < 0 or box[1] < 0 or box[2] > canvas.width or box[3] > canvas.height:
        raise ValueError("scratch canvas too small for a cluster at %r" % (box,))
    region = canvas.crop(box)
    canvas.paste(ImageChops.lighter(region, image), box)


def _fallback_anchor(font, raster, base_char, mark):
    """Centre the mark on the base ink when the font has no anchor for the pair.

    Should not happen for the corpus (it is checked by the caller), but a
    presentable fallback beats a crash or a mark stuck on the baseline.
    """
    base_image, bx, _ = raster.ink(base_char)
    mark_image, mx, _ = raster.ink(mark)
    dx = (bx + base_image.width / 2.0) - (mx + mark_image.width / 2.0)
    return (int(dx * font.upem / raster.size), 0)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--clusters", default=os.path.join(ROOT, "tools", "clusters.txt"))
    ap.add_argument("--out", default=os.path.join(ROOT, "core", "res", "atlas.bin"))
    ap.add_argument("--em", type=int, default=19)
    ap.add_argument("--bits", type=int, default=2, choices=(1, 2, 3, 4))
    ap.add_argument("--allow-unanchored", action="store_true",
                    help="build even if a mark has no anchor (marks will float)")
    args = ap.parse_args()

    if not os.path.exists(FONT_PATH):
        print("missing font: %s (run tools/get-libs.sh)" % FONT_PATH)
        return 1
    if not os.path.exists(args.clusters):
        print("missing cluster list: %s (run tools/ClusterDump)" % args.clusters)
        return 1

    font = Font(FONT_PATH)
    raster = Rasteriser(FONT_PATH, args.em)
    clusters = read_clusters(args.clusters)
    clusters.extend([(chr(c), []) for c in range(0x20, 0x7F)])

    seen = {}
    for base, marks in clusters:
        seen[cluster_key(ord(base), marks)] = (base, marks)

    records = []
    pixels = []
    missing = []
    unanchored = []
    above = 0
    below = 0
    for key in sorted(seen):
        base, marks = seen[key]
        if font.glyph(base) is None:
            missing.append(base)
            continue
        for mark in marks:
            if font.glyph(mark) is None:
                missing.append(mark)
        # A mark with no anchor still gets a bitmap, but it lands wherever the
        # font draws it by default, which for Amiri is a line too high. That is
        # invisible to any test that only checks pixels, so it fails the build.
        if marks and font.anchor_source(base) is None:
            unanchored.append((base, marks))
        canvas = compose(font, raster, base, marks)
        box = canvas.getbbox()
        advance = font.advance(font.glyph(base), args.em)
        if box is None:
            records.append((key, 0, 0, 0, 0, advance))
            pixels.append(None)  # keeps the pixel stream aligned with the records
            continue
        x0, y0, x1, y1 = box
        width = max(1, int(round((x1 - x0) / float(SUPERSAMPLE))))
        height = max(1, int(round((y1 - y0) / float(SUPERSAMPLE))))
        dx = int(round((x0 - ORIGIN[0]) / float(SUPERSAMPLE)))
        dy = int(round((y0 - ORIGIN[1]) / float(SUPERSAMPLE)))
        image = canvas.crop(box).resize((width, height), Image.LANCZOS)
        records.append((key, width, height, dx, dy, advance))
        pixels.append(image)
        above = max(above, -dy)
        below = max(below, dy + height)

    if missing:
        print("font has no glyph for: %s" % " ".join(sorted(set(missing))))
        return 1
    if unanchored and not args.allow_unanchored:
        for base, marks in unanchored[:10]:
            print("  U+%04X with %s" % (ord(base), " ".join("U+%04X" % ord(m) for m in marks)))
        print("%d clusters have no mark anchor (use --allow-unanchored to build anyway)"
              % len(unanchored))
        return 1

    ascent, descent = raster.font.getmetrics()
    header = {
        "em": args.em,
        "ascent": int(round(ascent / float(SUPERSAMPLE))),
        "lineHeight": int(round((ascent + descent) / float(SUPERSAMPLE))),
        "above": above,
        "below": below,
        "bits": args.bits,
    }
    blob = pack(records, pixels, header)
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    with open(args.out, "wb") as handle:
        handle.write(blob)

    print("atlas        %s" % os.path.relpath(args.out, ROOT))
    print("clusters     %d" % len(records))
    print("em %d, ascent %d, line %d, above %d, below %d, %d bits"
          % (args.em, header["ascent"], header["lineHeight"], above, below, args.bits))
    print("size         %d bytes = %d KB" % (len(blob), len(blob) // 1024))
    return 0


def read_clusters(path):
    clusters = []
    with open(path, encoding="utf-8") as handle:
        for line in handle:
            parts = line.split()
            if len(parts) < 2:
                continue
            base = chr(int(parts[1], 16))
            marks = [chr(int(p, 16)) for p in parts[2:]]
            clusters.append((base, marks))
    return clusters


def pack(records, images, header):
    out = bytearray()
    out += b"GLF1"
    out += struct.pack(">BBBBBBHB", 1, header["em"], header["ascent"],
                       header["lineHeight"], header["above"], header["below"],
                       len(records), header["bits"])
    out += b"\x00"      # padding keeps the record table 8-byte friendly
    for key, width, height, dx, dy, advance in records:
        out += struct.pack(">QBBbbB", key, width, height, dx, dy, advance)

    levels = (1 << header["bits"]) - 1
    accumulator = 0
    used = 0
    for image in images:
        if image is None:
            continue
        data = image.tobytes()
        for value in data:
            level = (value * levels + 127) // 255
            accumulator = (accumulator << header["bits"]) | level
            used += header["bits"]
            while used >= 8:
                used -= 8
                out.append((accumulator >> used) & 0xFF)
    if used:
        out.append((accumulator << (8 - used)) & 0xFF)
    return bytes(out)


if __name__ == "__main__":
    sys.exit(main())
