#!/usr/bin/env python3
"""Fail the build if the JAR is not installable on a CLDC 1.1 handset.

Checks:
  * class file version is 45.3 (what preverify/WTK emits, and what old MTK JVMs expect)
  * every class carries the CLDC preverification StackMap attribute
  * no desktop-only API sneaked in (Calendar, TimeZone, ArrayList, StringBuilder, ...)
"""
import struct
import sys
import zipfile

EXPECTED = (45, 3)
FORBIDDEN = (
    "java/util/Calendar",
    "java/util/TimeZone",
    "java/util/ArrayList",
    "java/util/HashMap",
    "java/util/Collections",
    "java/util/regex/",
    "java/lang/StringBuilder",
    "java/util/Formatter",
    "java/lang/ThreadLocal",
)


def parse(path, data):
    magic, minor, major, count = struct.unpack(">IHHH", data[:10])
    if magic != 0xCAFEBABE:
        raise ValueError("not a class file")
    i = 10
    index = 1
    utf8 = []
    classes = []
    while index < count:
        tag = data[i]
        i += 1
        if tag == 1:
            length = struct.unpack(">H", data[i:i + 2])[0]
            i += 2
            utf8.append(data[i:i + length].decode("utf-8", "replace"))
            i += length
        elif tag in (7, 8, 16, 19, 20):
            if tag == 7:
                classes.append(struct.unpack(">H", data[i:i + 2])[0])
            i += 2
        elif tag == 15:
            i += 3
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            i += 4
        elif tag in (5, 6):
            i += 8
            index += 1
        else:
            raise ValueError("unknown constant pool tag %d" % tag)
        index += 1
    return minor, major, utf8, classes


def main():
    if len(sys.argv) < 2:
        print("usage: verify_jar.py <file.jar>")
        return 2
    jar = sys.argv[1]
    problems = []
    versions = set()
    missing_stackmap = []
    forbidden_hits = set()
    classes = 0

    with zipfile.ZipFile(jar) as z:
        for name in z.namelist():
            if not name.endswith(".class"):
                continue
            classes += 1
            minor, major, utf8, encoded = parse(name, z.read(name))
            versions.add((major, minor))
            if (major, minor) != EXPECTED:
                problems.append("%s has class version %d.%d" % (name, major, minor))
            if "StackMap" not in utf8:
                missing_stackmap.append(name)
            refs = set(utf8)
            for bad in FORBIDDEN:
                for ref in refs:
                    if ref == bad or (bad.endswith("/") and ref.startswith(bad)):
                        forbidden_hits.add("%s (%s)" % (ref, name))

    print("classes      : %d" % classes)
    print("class version: %s" % ", ".join("%d.%d" % v for v in sorted(versions)))
    print("stackmap     : %s" % ("all present" if not missing_stackmap
                                 else "MISSING in %d class(es)" % len(missing_stackmap)))
    if forbidden_hits:
        print("forbidden    : %s" % ", ".join(sorted(forbidden_hits)))
    else:
        print("forbidden    : none")

    for item in problems[:10]:
        print("  ! " + item)
    for name in missing_stackmap[:10]:
        print("  ! no StackMap: " + name)

    if problems or missing_stackmap or forbidden_hits:
        print("RESULT: NOT INSTALLABLE")
        return 1
    print("RESULT: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
