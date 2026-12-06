#!/usr/bin/env python3
"""Prove that verify_jar.py still rejects a jar with missing preverification data.

A gate that silently stops working is worse than no gate, and this one has
already been relaxed once (to allow branch-free methods to omit StackMap). So
every build takes a jar the verifier just accepted, renames the StackMap
attribute inside it (same-length name, so the constant pool stays valid but the
JVM would ignore the attribute), and asserts the verifier now fails.
"""
import os
import subprocess
import sys
import tempfile
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
VERIFY = os.path.join(ROOT, "tools", "verify_jar.py")


def main():
    if len(sys.argv) != 2:
        print("usage: gate_selftest.py <jar that should pass>")
        return 2
    jar = sys.argv[1]
    handle, broken = tempfile.mkstemp(suffix=".jar")
    os.close(handle)
    try:
        with zipfile.ZipFile(jar) as src, zipfile.ZipFile(broken, "w", zipfile.ZIP_DEFLATED) as dst:
            for info in src.infolist():
                data = src.read(info.filename)
                if info.filename.endswith(".class"):
                    data = data.replace(b"StackMap", b"StakMapX")
                dst.writestr(info.filename, data)
        result = subprocess.run([sys.executable, VERIFY, broken],
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        if result.returncode == 0:
            print("   gate is blind: a jar without StackMap passed")
            return 1
        print("   gate rejects a jar with StackMap stripped: ok")
        return 0
    finally:
        os.unlink(broken)


if __name__ == "__main__":
    sys.exit(main())
