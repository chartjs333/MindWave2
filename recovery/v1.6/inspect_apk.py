#!/usr/bin/env python3
"""List DEX class names in a MindWave APK without third-party dependencies."""
import argparse
import hashlib
import json
import struct
import zipfile


def inspect(path):
    with open(path, "rb") as f:
        apk = f.read()
    with zipfile.ZipFile(path) as z:
        dex = z.read("classes.dex")
        names = z.namelist()

    def u32(off):
        return struct.unpack_from("<I", dex, off)[0]

    def uleb(off):
        result, shift = 0, 0
        while True:
            b = dex[off]
            off += 1
            result |= (b & 127) << shift
            if not b & 128:
                return off, result
            shift += 7

    nstrings, soff = u32(56), u32(60)
    strings = []
    for i in range(nstrings):
        off = u32(soff + 4 * i)
        off, _ = uleb(off)
        end = dex.index(0, off)
        strings.append(dex[off:end].decode("utf-8", "replace"))

    ntypes, toff = u32(64), u32(68)
    types = [strings[u32(toff + 4 * i)] for i in range(ntypes)]
    nclasses, coff = u32(96), u32(100)
    classes = []
    for i in range(nclasses):
        index = u32(coff + 32 * i)
        classes.append(types[index])

    return {
        "apk_sha256": hashlib.sha256(apk).hexdigest(),
        "dex_sha256": hashlib.sha256(dex).hexdigest(),
        "apk_entries": names,
        "class_count": nclasses,
        "classes": [name for name in classes if name.startswith("Lorg/eegjournal/mobile/")],
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("apk")
    args = parser.parse_args()
    print(json.dumps(inspect(args.apk), indent=2, ensure_ascii=False))
