#!/usr/bin/env python3
"""Centre Anek's capitals and Devanagari headline in their line box.

Anek ships with a 1.01 em ascent and a 0.69 em descent, so labels ride high in buttons and rows.
This rewrites only the vertical metrics (hhea and OS/2); no outline is touched. Anek is under the
SIL Open Font License 1.1 with no reserved font name, which permits modified versions.

Usage: balance_font.py AnekDevanagari[wdth,wght].ttf app/src/main/res/font/anek.ttf
"""
import struct
import sys

ASCENT, DESCENT = 1.00, 0.36  # em; their midpoint is 0.32 em, half the cap height


def checksum(data: bytes) -> int:
    data += b"\0" * (-len(data) % 4)
    return sum(struct.unpack(f">{len(data) // 4}I", data)) & 0xFFFFFFFF


def main(src: str, dst: str) -> None:
    font = bytearray(open(src, "rb").read())
    tables = {}
    for i in range(struct.unpack_from(">H", font, 4)[0]):
        entry = 12 + 16 * i
        tables[bytes(font[entry:entry + 4]).decode()] = (entry, *struct.unpack_from(">II", font, entry + 8))

    head, hhea, os2 = (tables[t][1] for t in ("head", "hhea", "OS/2"))
    em = struct.unpack_from(">H", font, head + 18)[0]
    up, down = round(ASCENT * em), round(DESCENT * em)
    struct.pack_into(">hhh", font, hhea + 4, up, -down, 0)
    struct.pack_into(">hhhHH", font, os2 + 68, up, -down, 0, up, down)

    struct.pack_into(">I", font, head + 8, 0)
    for entry, offset, length in tables.values():
        struct.pack_into(">I", font, entry + 4, checksum(bytes(font[offset:offset + length])))
    struct.pack_into(">I", font, head + 8, (0xB1B0AFBA - checksum(bytes(font))) & 0xFFFFFFFF)
    open(dst, "wb").write(font)


if __name__ == "__main__":
    main(*sys.argv[1:3])
