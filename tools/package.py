#!/usr/bin/env python3
"""Assemble the JAR (manifest + resources + classes) and generate the matching JAD.

The JAD must describe exactly the JAR we just wrote, otherwise S30+ phones reject
the install with "JAR size mismatch", so both are produced here, together.
"""
import argparse
import os
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def read_conf(path):
    conf = {}
    with open(path, "r", encoding="utf-8") as fh:
        for raw in fh:
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            conf[key.strip()] = value.strip()
    return conf


def write_resources(zout, res_dir):
    """Add a resource tree to the JAR, keeping the directory layout.

    .bin and .png payloads are already compact, so they are STOREd rather than
    deflated: the handset then reads them straight out of the JAR instead of
    spending its cycles inflating 700 KB on every launch.
    """
    if not os.path.isdir(res_dir):
        return
    for base, _, files in os.walk(res_dir):
        for name in sorted(files):
            path = os.path.join(base, name)
            arcname = os.path.relpath(path, res_dir).replace(os.sep, "/")
            method = zipfile.ZIP_STORED if name.endswith((".bin", ".png")) \
                else zipfile.ZIP_DEFLATED
            zout.write(path, arcname=arcname, compress_type=method)


def wrap_manifest(attributes):
    """JAR manifest: max 72 bytes per physical line, continuations start with a space."""
    out = []
    for key, value in attributes:
        line = "%s: %s" % (key, value)
        data = line.encode("utf-8")
        if len(data) <= 72:
            out.append(line)
            continue
        chunk, used = "", 0
        for ch in line:
            size = len(ch.encode("utf-8"))
            if used + size > 72:
                out.append(chunk)
                chunk, used = " ", 1  # continuation space counts toward the limit
            chunk += ch
            used += size
        out.append(chunk)
    return ("\r\n".join(out) + "\r\n\r\n").encode("utf-8")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--app", required=True)
    ap.add_argument("--classes", required=True)
    ap.add_argument("--dist", required=True)
    args = ap.parse_args()

    app_dir = os.path.join(ROOT, "apps", args.app)
    conf = read_conf(os.path.join(app_dir, "app.conf"))
    res_dir = os.path.join(app_dir, "res")
    os.makedirs(args.dist, exist_ok=True)

    jar_path = os.path.join(args.dist, args.app + ".jar")
    jad_path = os.path.join(args.dist, args.app + ".jad")

    manifest_attrs = [
        ("Manifest-Version", "1.0"),
        ("MIDlet-Name", conf["name"]),
        ("MIDlet-Vendor", conf["vendor"]),
        ("MIDlet-Version", conf["version"]),
        ("MIDlet-1", "%s, %s, %s" % (conf["name"], conf.get("icon", ""), conf["midlet"])),
        ("MicroEdition-Configuration", "CLDC-1.1"),
        ("MicroEdition-Profile", "MIDP-2.0"),
    ]
    if conf.get("description"):
        manifest_attrs.insert(1, ("MIDlet-Description", conf["description"]))

    with zipfile.ZipFile(jar_path, "w", zipfile.ZIP_DEFLATED) as zout:
        zout.writestr("META-INF/MANIFEST.MF", wrap_manifest(manifest_attrs))
        write_resources(zout, os.path.join(ROOT, "core", "res"))
        write_resources(zout, res_dir)
        with zipfile.ZipFile(args.classes) as cin:
            for info in cin.infolist():
                if info.is_dir():
                    continue
                data = cin.read(info.filename)
                zout.writestr(info.filename, data)

    jar_size = os.path.getsize(jar_path)

    jad_lines = ["MIDlet-Name: %s" % conf["name"]]
    if conf.get("description"):
        jad_lines.append("MIDlet-Description: %s" % conf["description"])
    jad_lines += [
        "MIDlet-Version: %s" % conf["version"],
        "MIDlet-Vendor: %s" % conf["vendor"],
        "MIDlet-1: %s, %s, %s" % (conf["name"], conf.get("icon", ""), conf["midlet"]),
        "MicroEdition-Configuration: CLDC-1.1",
        "MicroEdition-Profile: MIDP-2.0",
        "MIDlet-Jar-URL: %s.jar" % args.app,
        "MIDlet-Jar-Size: %d" % jar_size,
    ]
    with open(jad_path, "w", encoding="utf-8", newline="\r\n") as fh:
        fh.write("\n".join(jad_lines) + "\n")

    print("%-28s %7d bytes" % (os.path.basename(jar_path), jar_size))
    print("%-28s %7d bytes" % (os.path.basename(jad_path), os.path.getsize(jad_path)))


if __name__ == "__main__":
    sys.exit(main())
