#!/usr/bin/env python3
"""Fail the build if the JAR is not installable on a CLDC 1.1 handset.

Checks:
  * class file version is 45.3 (what preverify/WTK emits, and what old MTK JVMs expect)
  * every method that needs a StackMap attribute has one
  * no desktop-only API sneaked in (Calendar, TimeZone, ArrayList, StringBuilder, ...)

The StackMap rule follows the CLDC preverification spec rather than intuition:
a stack map is needed at every branch target, so a method with no branch, no
switch and no exception handler needs none. ProGuard therefore omits the
attribute for such methods (a class whose only code is a static array
initialiser, for example) and old handsets run those classes fine. Demanding a
StackMap everywhere rejects valid jars -- exactly what happened to
ar/Forms.class, whose only code is its static initialiser.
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

# Opcodes that create a branch target, i.e. the ones that force a stack map.
BRANCHES = set(range(0x99, 0xA9)) | set(range(0xC6, 0xCA)) | {0xAA, 0xAB}

# Instruction lengths. 0xAA (tableswitch), 0xAB (lookupswitch) and 0xC4 (wide)
# are variable and handled explicitly in the walker.
LENGTH = {op: 1 for op in range(0x100)}
for op in (0x10, 0x12, 0x15, 0x16, 0x17, 0x18, 0x19, 0x36, 0x37, 0x38, 0x39, 0x3A, 0xA9, 0xBC):
    LENGTH[op] = 2
for op in (0x11, 0x13, 0x14, 0x84, 0xB2, 0xB3, 0xB4, 0xB5, 0xB6, 0xB7, 0xB8,
           0xBB, 0xBD, 0xC0, 0xC1, 0xC6, 0xC7):
    LENGTH[op] = 3
for op in range(0x99, 0xA9):
    LENGTH[op] = 3
LENGTH[0xC5] = 4
for op in (0xB9, 0xBA, 0xC8, 0xC9):
    LENGTH[op] = 5


class Reader(object):
    def __init__(self, data):
        self.data = data
        self.pos = 0

    def u1(self):
        value = self.data[self.pos]
        self.pos += 1
        return value

    def u2(self):
        value = struct.unpack(">H", self.data[self.pos:self.pos + 2])[0]
        self.pos += 2
        return value

    def u4(self):
        value = struct.unpack(">I", self.data[self.pos:self.pos + 4])[0]
        self.pos += 4
        return value

    def skip(self, count):
        self.pos += count


def read_constant_pool(reader):
    """Return {constant-pool index: text} for the UTF-8 entries."""
    count = reader.u2()
    utf8 = {}
    index = 1
    while index < count:
        tag = reader.u1()
        if tag == 1:
            length = reader.u2()
            utf8[index] = reader.data[reader.pos:reader.pos + length].decode("utf-8", "replace")
            reader.skip(length)
        elif tag in (7, 8, 16, 19, 20):
            reader.skip(2)
        elif tag == 15:
            reader.skip(3)
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            reader.skip(4)
        elif tag in (5, 6):
            reader.skip(8)
            index += 1  # long/double occupy two slots
        else:
            raise ValueError("unknown constant pool tag %d" % tag)
        index += 1
    return utf8


def is_branchy(code, handler_count):
    """True if the code has any branch target, so a StackMap is required."""
    if handler_count:
        return True
    offset = 0
    size = len(code)
    while offset < size:
        op = code[offset]
        if op in BRANCHES:
            return True
        if op == 0xAA:  # tableswitch
            base = offset + 1 + ((4 - ((offset + 1) % 4)) % 4)
            low = struct.unpack(">i", code[base + 4:base + 8])[0]
            high = struct.unpack(">i", code[base + 8:base + 12])[0]
            offset = base + 12 + (high - low + 1) * 4
        elif op == 0xAB:  # lookupswitch
            base = offset + 1 + ((4 - ((offset + 1) % 4)) % 4)
            pairs = struct.unpack(">i", code[base + 4:base + 8])[0]
            offset = base + 8 + pairs * 8
        elif op == 0xC4:  # wide
            offset += 6 if code[offset + 1] == 0x84 else 4
        else:
            offset += LENGTH[op]
    return False


def read_code(reader, utf8):
    """Parse one Code attribute; return (is_branchy, has_stackmap)."""
    reader.skip(4)  # max_stack, max_locals
    code_length = reader.u4()
    code = reader.data[reader.pos:reader.pos + code_length]
    reader.skip(code_length)
    handler_count = reader.u2()
    reader.skip(handler_count * 8)
    has_stackmap = False
    for _ in range(reader.u2()):
        name = utf8.get(reader.u2(), "")
        length = reader.u4()
        if name in ("StackMap", "StackMapTable"):
            has_stackmap = True
        reader.skip(length)
    return is_branchy(code, handler_count), has_stackmap


def scan_class(data):
    """Return (minor, major, utf8 constants, methods missing a needed StackMap)."""
    reader = Reader(data)
    if reader.u4() != 0xCAFEBABE:
        raise ValueError("not a class file")
    minor = reader.u2()
    major = reader.u2()
    utf8 = read_constant_pool(reader)
    reader.skip(6)                   # access flags, this class, super class
    reader.skip(2 * reader.u2())     # interfaces
    missing = []
    for kind in ("field", "method"):
        for _ in range(reader.u2()):
            reader.skip(2)           # access flags
            name = utf8.get(reader.u2(), "?")
            reader.skip(2)           # descriptor
            for _ in range(reader.u2()):
                attr = utf8.get(reader.u2(), "")
                length = reader.u4()
                end = reader.pos + length
                if kind == "method" and attr == "Code":
                    branchy, has_stackmap = read_code(reader, utf8)
                    if branchy and not has_stackmap:
                        missing.append(name)
                reader.pos = end
    return minor, major, utf8, missing


def main():
    if len(sys.argv) < 2:
        print("usage: verify_jar.py <file.jar>")
        return 2
    jar = sys.argv[1]
    bad_version = []
    no_stackmap = []
    forbidden_hits = set()
    classes = 0
    versions = set()

    with zipfile.ZipFile(jar) as z:
        for name in z.namelist():
            if not name.endswith(".class"):
                continue
            classes += 1
            try:
                minor, major, utf8, missing = scan_class(z.read(name))
            except Exception as error:  # a class we cannot parse is a build problem
                bad_version.append("%s unreadable: %s" % (name, error))
                continue
            versions.add((major, minor))
            if (major, minor) != EXPECTED:
                bad_version.append("%s has class version %d.%d" % (name, major, minor))
            for method in missing:
                no_stackmap.append("%s.%s" % (name, method))
            refs = set(utf8.values())
            for bad in FORBIDDEN:
                for ref in refs:
                    if ref == bad or (bad.endswith("/") and ref.startswith(bad)):
                        forbidden_hits.add("%s (%s)" % (ref, name))

    print("classes      : %d" % classes)
    print("class version: %s" % ", ".join("%d.%d" % v for v in sorted(versions)))
    print("stackmap     : %s" % ("all needed present" if not no_stackmap
                                 else "MISSING in %d method(s)" % len(no_stackmap)))
    if forbidden_hits:
        print("forbidden    : %s" % ", ".join(sorted(forbidden_hits)))
    else:
        print("forbidden    : none")

    for item in bad_version[:10]:
        print("  ! " + item)
    for name in no_stackmap[:10]:
        print("  ! no StackMap: " + name)

    if bad_version or no_stackmap or forbidden_hits:
        print("RESULT: NOT INSTALLABLE")
        return 1
    print("RESULT: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
