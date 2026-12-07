#!/usr/bin/env python3
"""Print and sanity-check a packed atlas, so a broken build fails loudly.

The on-device reader trusts this file completely: it indexes the record table by
binary search and walks the pixel blob by summing areas. If the counts disagree
the reader draws smear, which is expensive to diagnose on a handset over
Bluetooth. Checking it here costs a second.
"""
import struct
import sys

HEADER = struct.Struct(">BBBBBBHB")
RECORD = struct.Struct(">QBBbbB")
MAGIC = b"GLF1"


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else "core/res/atlas.bin"
    data = open(path, "rb").read()
    if data[:4] != MAGIC:
        print("not an atlas: %r" % data[:4])
        return 1

    version, em, ascent, line, above, below, count, bits = HEADER.unpack(data[4:13])
    if version != 1:
        print("unknown atlas version %d" % version)
        return 1
    start = 4 + HEADER.size + 1
    if len(data) < start + count * RECORD.size:
        print("truncated: %d records need %d bytes, file has %d"
              % (count, start + count * RECORD.size, len(data)))
        return 1

    total = 0
    keys = []
    for i in range(count):
        key, width, height, dx, dy, advance = RECORD.unpack(
            data[start + i * RECORD.size:start + (i + 1) * RECORD.size])
        if keys and key <= keys[-1]:
            print("record %d is not sorted after %d" % (key, keys[-1]))
            return 1
        keys.append(key)
        total += width * height

    expected = start + count * RECORD.size + (total * bits + 7) // 8
    if len(data) != expected:
        print("pixel blob is %d bytes, records describe %d"
              % (len(data) - start - count * RECORD.size, expected - start - count * RECORD.size))
        return 1

    # Ink envelope: what the line pitch has to cover.
    ink_above = 0
    ink_below = 0
    for i in range(count):
        key, width, height, dx, dy, advance = RECORD.unpack(
            data[start + i * RECORD.size:start + (i + 1) * RECORD.size])
        if height:
            ink_above = max(ink_above, -dy)
            ink_below = max(ink_below, dy + height)
    if (ink_above, ink_below) != (above, below):
        print("header says ink spans -%d..+%d, records say -%d..+%d"
              % (above, below, ink_above, ink_below))
        return 1

    print("%s: %d clusters, em %d, %d bits, %d KB, ink -%d..+%d, line pitch %d"
          % (path, count, em, bits, len(data) // 1024, above, below, above + below + 1))
    return 0


if __name__ == "__main__":
    sys.exit(main())
