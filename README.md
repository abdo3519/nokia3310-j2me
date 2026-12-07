# Nokia 3310 (2017) TA-1030 — J2ME apps

Java ME (CLDC 1.1 / MIDP 2.0) applications for the **Nokia 3310 2G (TA-1030)**:
Series 30+ on a MediaTek MT6260, 240x320 screen, 16 MB storage, microSD, Bluetooth 3.0, GPRS only.

Apps: **Quran** (reader, Uthmani + simple scripts) and **Azkar** (adhkar counters),
both Arabic-first, plus the **probe** MIDlet that measures the hardware.

The reader is built: text engine, glyph atlas, both scripts, bookmarks, resume
and progress. Azkar and the prayer-time/Qibla screens are next.

## How the Arabic works

MIDP has neither shaping nor bidi, and the handset font cannot be trusted, so the
text is drawn from bitmaps generated at build time from **Amiri** (SIL OFL):

* `tools/make_atlas.py` rasterises one bitmap per drawable **cluster** — a shaped
  letter together with its harakat — 1,294 of them for the whole Quran, packed at
  2 bits per pixel into 95 KB. Harakat are placed from Amiri's own GPOS `mark`
  and `mkmk` anchors, so nothing is eyeballed. The generator refuses to build if
  any mark in the corpus has no anchor: an unanchored mark still produces pixels,
  it just sits a line too high.
* `core/src/ar/ArabicShaper.java` maps letters to presentation forms, applies
  joining classes, lam-alef ligatures and the tanwin-before-alef shift, and
  returns cells in visual order. ASCII runs (ayah numbers) keep their own order.
* `core/src/ar/TextLayout.java` wraps by token, draws each line right to left, and
  records the ayah each line starts in — bookmarks and progress read from the
  text, not from a counter that can drift.
* `core/src/ar/BitmapFont.java` keeps the atlas packed and composites one line
  into an ARGB band, so a screen of text costs one `drawRGB` per line.
* Quran text itself is a per-surah order-1 range-coded stream (662 KB for both
  scripts instead of 2.7 MB of UTF-8), decoded by `core/src/ar/TextCodec.java`.

`tools/ProofPage` renders a surah through exactly the reader's code path to a
PNG, and CI publishes those pages, so typography can be reviewed without a phone.

## Why a probe first

Documentation for this handset is contradictory, and the Arabic question is the
one that decides the whole architecture:

* MIDP 2.0 has no bidi and no Arabic shaping, so `Font.drawString` can only be
  trusted if the firmware font happens to do shaping itself.
* The JAR heap limit is undocumented. Quran text is ~330 KB, so whether a whole
  surah fits in memory decides the streaming design.

The probe prints canvas size, system properties, real heap, RMS round-trip,
PNG alpha support, `drawRGB` behaviour, optional API presence, and draws an
Arabic string with **both** the device font and a bitmap strip rendered in CI,
so the two can be compared on the actual screen.

## Build

CI (GitHub Actions) is the reference build: JDK 8 + ProGuard 6.2.2.

```bash
./tools/get-libs.sh                  # CLDC/MIDP API stubs, ProGuard, Amiri font
python -m pip install -r requirements-build.txt   # Pillow + fontTools, atlas only
python tools/make_atlas.py           # -> core/res/atlas.bin
python tools/gen_surahs.py           # -> apps/quran/src/quran/Surahs.java
python tools/make_assets.py quran    # -> icon
./tools/build.sh quran               # -> dist/quran.jar + dist/quran.jad
```

CI jobs: **probe** (hardware), **text engine** (atlas + proof pages),
**quran** (surah table, whole-Quran reader check, MIDlet).

`tools/build.sh` compiles with `-source 1.4 -bootclasspath cldcapi11.jar:midpapi20.jar`
on JDK 8, and falls back to `-source 8 -classpath` on newer JDKs. ProGuard then
performs CLDC preverification (`-microedition`) and emits class version 45.3,
which is what the old `preverify` tool produced and what MTK JVMs expect.

`verify_jar.py` fails the build if any class is not 45.3, lacks the `StackMap`
attribute, or references APIs missing from CLDC/MIDP (`Calendar`, `TimeZone`,
`ArrayList`, `StringBuilder`, ...).

## Install on the phone

1. Send `quran.jad` to the phone over Bluetooth, then `quran.jar` (same folder
   if the phone has one), or copy both to the microSD root.
2. Open the JAD/JAR from the phone; accept the "untrusted application" prompt.
3. The phone must install to the card, not internal memory (only ~1.4 MB free).

## Layout

```
core/src/        shared code (Arabic shaper, glyph font, layout, RMS) - future
apps/<id>/       one MIDlet per app: app.conf + src + res
tools/           build.sh, package.py, verify_jar.py, make_assets.py
data/            Quran text and adhkar content (added with the apps)
```

## Device constraints driving the design

| Constraint | Consequence |
|---|---|
| 240x320, keypad only | Custom `Canvas` UI, `keyRepeated` handled manually |
| Unknown heap (< 1 MB expected) | One surah in memory at a time, re-decoded on script change |
| Unsigned app | No JSR-75 `FileConnection`; persistence via RMS only |
| No TLS | Everything offline |
| 16 MB internal, ~1.4 MB free | Install to microSD, keep JARs small |
| No `java.util.TimeZone`/`Calendar` | Prayer times and Hijri dates use own arithmetic |
| Egypt DST | Local time = UTC+2, +3 between last Friday of April and last Thursday of October |
