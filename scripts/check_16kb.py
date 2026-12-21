#!/usr/bin/env python3
"""Comprueba que las librerías nativas de un APK cargan en teléfonos con páginas de 16 KB.

Para cada .so de 64 bits (arm64-v8a, x86_64) mira dos cosas:
  - cada segmento LOAD del ELF está alineado a 16 KB (p_align >= 16384);
  - si va sin comprimir dentro del APK, empieza en un múltiplo de 16 KB.
Sale con código 1 si alguna falla. Uso: check_16kb.py app-debug.apk
"""
import struct
import sys
import zipfile

PAGE = 16384


def load_aligns(data):
    if data[:4] != b"\x7fELF" or data[4] != 2:  # solo ELF de 64 bits
        return []
    phoff = struct.unpack_from("<Q", data, 32)[0]
    phentsize, phnum = struct.unpack_from("<HH", data, 54)
    aligns = []
    for i in range(phnum):
        base = phoff + i * phentsize
        if struct.unpack_from("<I", data, base)[0] == 1:  # PT_LOAD
            aligns.append(struct.unpack_from("<Q", data, base + 48)[0])
    return aligns


def main(path):
    bad = []
    with zipfile.ZipFile(path) as apk, open(path, "rb") as raw:
        for info in apk.infolist():
            name = info.filename
            if not name.endswith(".so") or not ("arm64-v8a" in name or "x86_64" in name):
                continue
            aligns = load_aligns(apk.read(name))
            problems = [f"segmento LOAD alineado a {a}" for a in aligns if a < PAGE]
            if info.compress_type == zipfile.ZIP_STORED:
                raw.seek(info.header_offset + 26)
                name_len, extra_len = struct.unpack("<HH", raw.read(4))
                offset = info.header_offset + 30 + name_len + extra_len
                if offset % PAGE:
                    problems.append(f"empieza en {offset}, no en múltiplo de 16 KB dentro del APK")
            print(("FALLA " if problems else "ok    ") + name + ("" if not problems else ": " + "; ".join(problems)))
            if problems:
                bad.append(name)
    if bad:
        print(f"\n{len(bad)} librerías no son compatibles con páginas de 16 KB.")
        return 1
    print("\nTodas las librerías nativas de 64 bits son compatibles con páginas de 16 KB.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
