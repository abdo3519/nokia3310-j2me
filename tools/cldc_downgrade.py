#!/usr/bin/env python3
"""Rewrite java/lang/StringBuilder references to java/lang/StringBuffer.

Why this exists: javac from JDK 9+ compiles every `a + b` into a StringBuilder
chain, and CLDC 1.1 has no StringBuilder. JDK 8 (the CI toolchain) emits
StringBuffer instead, so the shipped build is unaffected.

Local builds on a modern JDK are normalised here so that the artifact is
identical in substance: StringBuffer has the same method set and descriptors,
so only the constant-pool UTF-8 entries need editing. Every entry is length
prefixed and class files reference the pool by index, never by byte offset, so
replacing the text with a shorter one is safe.

This is a build-time convenience, not a bytecode backport: if anything other
than these two class names needs changing, the build should fail instead.
"""
import struct
import sys
import zipfile

OLD_CLASS = b"java/lang/StringBuilder"
NEW_CLASS = b"java/lang/StringBuffer"
OLD_DESC = b"Ljava/lang/StringBuilder;"
NEW_DESC = b"Ljava/lang/StringBuffer;"

# constant pool tag -> payload size after the tag byte (tag 1 is variable)
PAYLOAD = {
    3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4,
    15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2,
}


def rewrite_class(data):
    magic, minor, major, count = struct.unpack(">IHHH", data[:10])
    if magic != 0xCAFEBABE:
        raise ValueError("not a class file")
    out = bytearray(data[:10])
    pos = 10
    index = 1
    hits = 0
    while index < count:
        tag = data[pos]
        if tag == 1:
            length = struct.unpack(">H", data[pos + 1:pos + 3])[0]
            text = data[pos + 3:pos + 3 + length]
            pos += 3 + length
            new = text.replace(OLD_CLASS, NEW_CLASS).replace(OLD_DESC, NEW_DESC)
            if new != text:
                hits += 1
            out += bytes((1,)) + struct.pack(">H", len(new)) + new
        else:
            if tag not in PAYLOAD:
                raise ValueError("unknown constant pool tag %d" % tag)
            size = PAYLOAD[tag]
            out += bytes((tag,)) + data[pos + 1:pos + 1 + size]
            pos += 1 + size
            if tag in (5, 6):  # long/double take two slots
                index += 1
        index += 1
    out += data[pos:]
    return bytes(out), hits


def main():
    if len(sys.argv) != 3:
        print("usage: cldc_downgrade.py <in.jar> <out.jar>")
        return 2
    src, dst = sys.argv[1], sys.argv[2]
    total = 0
    with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            data = zin.read(info.filename)
            if info.filename.endswith(".class") and OLD_CLASS in data:
                data, hits = rewrite_class(data)
                total += hits
            zout.writestr(info.filename, data)
    if total:
        print("normalised %d StringBuilder reference(s) -> StringBuffer" % total)
    else:
        print("no StringBuilder references (JDK 8 build, nothing to do)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
