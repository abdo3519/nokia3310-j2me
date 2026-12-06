#!/usr/bin/env python3
"""Build the Quran text resources that ship in the JAR.

Input : Tanzil plain-text downloads (two scripts, one ayah per line, "s|a|text")
Output: one coded stream per surah per script, plus a shared alphabet resource.

Why per surah and not one big blob: a JAR entry is a forward-only stream, and
surah-sized entries give random access with no seek, no index, and no large
decode buffer. A whole surah decodes in milliseconds on the target hardware.
"""
import os
import sys
import urllib.request

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import quran_codec  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCRIPTS = ("uthmani", "simple")
BASE_URL = ("https://tanzil.net/pub/download/index.php"
            "?quranType=%s&outType=txt-2&agree=true")
DIGITS = "0123456789"


def fetch(cache):
    os.makedirs(cache, exist_ok=True)
    paths = {}
    for script in SCRIPTS:
        path = os.path.join(cache, script + ".txt")
        if not os.path.exists(path) or os.path.getsize(path) < 100000:
            url = BASE_URL % script
            print("fetch %s" % url)
            with urllib.request.urlopen(url, timeout=120) as response:
                data = response.read()
            with open(path, "wb") as handle:
                handle.write(data)
        paths[script] = path
    return paths


def parse(path):
    """Return {surah: [(ayah, text), ...]} in file order."""
    surahs = {}
    with open(path, encoding="utf-8") as handle:
        for line in handle:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split("|")
            if len(parts) != 3:
                continue
            surah, ayah, text = int(parts[0]), int(parts[1]), parts[2]
            surahs.setdefault(surah, []).append((ayah, text))
    return surahs


def alphabet_for(surahs):
    chars = set()
    for ayahs in surahs.values():
        for _, text in ayahs:
            chars.update(text)
    chars.update(DIGITS)
    chars.add(quran_codec.SEP)
    chars.add("\u0001")  # end of surah
    return "".join(sorted(chars))


def surah_stream(ayahs, with_end=True):
    """Ayah text, separator, ayah number digits, ... then end-of-surah."""
    pieces = []
    for ayah, text in ayahs:
        pieces.append(text)
        pieces.append(quran_codec.SEP)
        pieces.append(str(ayah))
    if with_end:
        pieces.append("\u0001")
    return "".join(pieces)


def write_alphabet(path, alphabet):
    blob = bytearray([len(alphabet)])
    for ch in alphabet:
        blob += ch.encode("utf-16-be")
    with open(path, "wb") as handle:
        handle.write(bytes(blob))


def build(paths, out):
    os.makedirs(out, exist_ok=True)
    parsed = dict((script, parse(paths[script])) for script in SCRIPTS)
    # One alphabet for both scripts keeps the decoder simple and the resource
    # count low; the extra symbols cost a few bytes of model, nothing else.
    alphabet = alphabet_for(parsed["uthmani"])
    merged = alphabet_for(parsed["simple"])
    alphabet = "".join(sorted(set(alphabet) | set(merged)))

    write_alphabet(os.path.join(out, "alphabet.bin"), alphabet)
    print("alphabet     %d symbols: %s" % (len(alphabet), repr(alphabet)))

    total = 0
    for index, script in enumerate(SCRIPTS):
        directory = os.path.join(out, str(index))
        os.makedirs(directory, exist_ok=True)
        script_bytes = 0
        for surah in sorted(parsed[script]):
            text = surah_stream(sorted(parsed[script][surah]))
            blob = quran_codec.encode(text, alphabet)
            with open(os.path.join(directory, "s%03d.bin" % surah), "wb") as handle:
                handle.write(blob)
            script_bytes += len(blob)
        total += script_bytes
        print("%-12s %3d surahs, %7d bytes = %4d KB" % (script, len(parsed[script]),
                                                        script_bytes, script_bytes // 1024))
    print("total        %d bytes = %d KB" % (total, total // 1024))
    return alphabet, parsed


def build_fixtures(alphabet, parsed, out):
    """Small committed sample so CI can prove the Java decoder reads what
    the Python encoder wrote, without downloading anything."""
    os.makedirs(out, exist_ok=True)
    write_alphabet(os.path.join(out, "alphabet.bin"), alphabet)
    manifest = []
    for index, script in enumerate(SCRIPTS):
        for surah in (1, 112):
            stream = surah_stream(sorted(parsed[script][surah]))
            text = surah_stream(sorted(parsed[script][surah]), with_end=False)
            blob = quran_codec.encode(stream, alphabet)
            name = "s%d_%03d" % (index, surah)
            with open(os.path.join(out, name + ".bin"), "wb") as handle:
                handle.write(blob)
            with open(os.path.join(out, name + ".txt"), "wb") as handle:
                handle.write(b"\xfe\xff" + text.encode("utf-16-be"))
            manifest.append("%s %d" % (name, len(blob)))
            print("fixture %-10s %4d bytes, %d chars" % (name, len(blob), len(text)))
    with open(os.path.join(out, "manifest.txt"), "w") as handle:
        handle.write("\n".join(manifest) + "\n")


def main():
    args = sys.argv[1:]
    cache = os.path.join(ROOT, "build", "cache")
    if "--fixtures" in args:
        out = os.path.join(ROOT, "testdata")
        paths = fetch(cache)
        parsed = dict((script, parse(paths[script])) for script in SCRIPTS)
        alphabet = build_alphabet(parsed)
        build_fixtures(alphabet, parsed, out)
        return 0

    out = os.path.join(ROOT, "apps", "quran", "res", "q")
    for i, arg in enumerate(args):
        if arg == "--cache":
            cache = args[i + 1]
        if arg == "--out":
            out = args[i + 1]
    paths = fetch(cache)
    build(paths, out)
    return 0


def build_alphabet(parsed):
    alphabet = set()
    for script in SCRIPTS:
        alphabet |= set(alphabet_for(parsed[script]))
    return "".join(sorted(alphabet))


if __name__ == "__main__":
    sys.exit(main())
