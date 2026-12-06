# Nokia 3310 (2017) TA-1030 — J2ME apps

Java ME (CLDC 1.1 / MIDP 2.0) applications for the **Nokia 3310 2G (TA-1030)**:
Series 30+ on a MediaTek MT6260, 240x320 screen, 16 MB storage, microSD, Bluetooth 3.0, GPRS only.

Planned apps: **Azkar** (adhkar counters) and **Quran** (Uthmani + simple scripts),
both Arabic-first. The current build is the **probe** MIDlet, which measures the
hardware before any real app is written.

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
./tools/get-libs.sh      # CLDC/MIDP API stubs, ProGuard, Amiri font
python tools/make_assets.py probe
./tools/build.sh probe   # -> dist/probe.jar + dist/probe.jad
python tools/verify_jar.py dist/probe.jar
```

`tools/build.sh` compiles with `-source 1.4 -bootclasspath cldcapi11.jar:midpapi20.jar`
on JDK 8, and falls back to `-source 8 -classpath` on newer JDKs. ProGuard then
performs CLDC preverification (`-microedition`) and emits class version 45.3,
which is what the old `preverify` tool produced and what MTK JVMs expect.

`verify_jar.py` fails the build if any class is not 45.3, lacks the `StackMap`
attribute, or references APIs missing from CLDC/MIDP (`Calendar`, `TimeZone`,
`ArrayList`, `StringBuilder`, ...).

## Install on the phone

1. Send `probe.jad` to the phone over Bluetooth, then `probe.jar` (same folder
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
| Unknown heap (< 1 MB expected) | Stream one surah at a time, never the full text |
| Unsigned app | No JSR-75 `FileConnection`; persistence via RMS only |
| No TLS | Everything offline |
| 16 MB internal, ~1.4 MB free | Install to microSD, keep JARs small |
| No `java.util.TimeZone`/`Calendar` | Prayer times and Hijri dates use own arithmetic |
| Egypt DST | Local time = UTC+2, +3 between last Friday of April and last Thursday of October |
