#!/usr/bin/env python3
"""Builds the photos the app is tested against, EXIF written by hand.

Three files land in the output directory:

  gps-photo.jpg   a JPEG carrying GPS coordinates, a date, a phone and lens
                  name, serial numbers, an author, a comment and a thumbnail
  tagged.png      a PNG carrying an eXIf block plus tEXt and tIME chunks
  plain.jpg       a JPEG with no metadata at all, for the empty case

The EXIF is assembled as raw TIFF rather than with a library, so the test file
is exactly as described here and the test does not depend on what some other
package decides to write. Pillow only draws the pictures.

    /usr/bin/python3 tools/make_test_photos.py out/
"""

import os
import struct
import sys
import zlib
from io import BytesIO

from PIL import Image, ImageDraw

BYTE, ASCII, SHORT, LONG, RATIONAL, UNDEFINED, SRATIONAL = 1, 2, 3, 4, 5, 7, 10
WIDTHS = {BYTE: 1, ASCII: 1, SHORT: 2, LONG: 4, RATIONAL: 8, UNDEFINED: 1, SRATIONAL: 8}

# Dizengoff Square, Tel Aviv: 32.080400 N, 34.774800 E.
LATITUDE = ((32, 1), (4, 1), (4944, 100))
LONGITUDE = ((34, 1), (46, 1), (2928, 100))


def pack(tag, kind, values):
    """One IFD entry. Returns (tag, kind, count, inline_or_none, data_or_none)."""
    if kind in (ASCII, UNDEFINED):
        raw = values if isinstance(values, bytes) else (values + "\0").encode("ascii")
        count = len(raw)
    elif kind in (RATIONAL, SRATIONAL):
        raw = b"".join(struct.pack(">ii" if kind == SRATIONAL else ">II", n, d)
                       for n, d in values)
        count = len(values)
    elif kind == SHORT:
        raw = b"".join(struct.pack(">H", v) for v in values)
        count = len(values)
    elif kind == LONG:
        raw = b"".join(struct.pack(">I", v) for v in values)
        count = len(values)
    elif kind == BYTE:
        raw = bytes(values)
        count = len(values)
    else:
        raise ValueError(kind)

    if len(raw) <= 4:
        return tag, kind, count, raw.ljust(4, b"\0"), None
    return tag, kind, count, None, raw


def build_ifd(entries, base, next_ifd=0):
    """Serialises one IFD at `base`, with its overflow data right after it."""
    entries = sorted(entries, key=lambda e: e[0])
    header_size = 2 + 12 * len(entries) + 4
    out = struct.pack(">H", len(entries))
    blob = b""
    for tag, kind, count, inline, data in entries:
        if inline is not None:
            value = inline
        else:
            value = struct.pack(">I", base + header_size + len(blob))
            blob += data
            if len(blob) % 2:
                blob += b"\0"
        out += struct.pack(">HHI", tag, kind, count) + value
    out += struct.pack(">I", next_ifd)
    return out + blob


def exif_block(thumbnail):
    """The whole APP1 payload: "Exif\0\0" and a TIFF with IFD0, Exif, GPS, IFD1."""
    zeroth = [
        pack(0x010E, ASCII, "Sunset over the roof, from the balcony"),
        pack(0x010F, ASCII, "Apple"),
        pack(0x0110, ASCII, "iPhone 15 Pro"),
        pack(0x0112, SHORT, [1]),
        pack(0x011A, RATIONAL, [(72, 1)]),
        pack(0x011B, RATIONAL, [(72, 1)]),
        pack(0x0128, SHORT, [2]),
        pack(0x0131, ASCII, "17.4.1"),
        pack(0x0132, ASCII, "2026:08:14 19:42:07"),
        pack(0x013B, ASCII, "A. Photographer"),
        pack(0x8298, ASCII, "All rights reserved"),
    ]
    exif = [
        pack(0x829A, RATIONAL, [(1, 122)]),
        pack(0x829D, RATIONAL, [(179, 100)]),
        pack(0x8822, SHORT, [2]),
        pack(0x8827, SHORT, [64]),
        pack(0x9000, UNDEFINED, b"0232"),
        pack(0x9003, ASCII, "2026:08:14 19:42:07"),
        pack(0x9004, ASCII, "2026:08:14 19:42:07"),
        pack(0x9011, ASCII, "+03:00"),
        pack(0x9101, UNDEFINED, bytes([1, 2, 3, 0])),
        pack(0x9201, SRATIONAL, [(690, 100)]),
        pack(0x9202, RATIONAL, [(168, 100)]),
        pack(0x9203, SRATIONAL, [(412, 100)]),
        pack(0x9207, SHORT, [5]),
        pack(0x9209, SHORT, [16]),
        pack(0x920A, RATIONAL, [(677, 100)]),
        pack(0x927C, UNDEFINED, b"Apple iOS\0\0\x01MM\0*maker note, format is the maker's own"),
        pack(0x9286, UNDEFINED, b"ASCII\0\0\0Taken on the balcony at home"),
        pack(0x9291, ASCII, "042"),
        pack(0xA000, UNDEFINED, b"0100"),
        pack(0xA001, SHORT, [1]),
        pack(0xA002, LONG, [1200]),
        pack(0xA003, LONG, [1600]),
        pack(0xA217, SHORT, [2]),
        pack(0xA301, UNDEFINED, bytes([1])),
        pack(0xA402, SHORT, [0]),
        pack(0xA403, SHORT, [0]),
        pack(0xA404, RATIONAL, [(100, 100)]),
        pack(0xA405, SHORT, [24]),
        pack(0xA406, SHORT, [0]),
        pack(0xA420, ASCII, "9F2C41A7B30E4D18"),
        pack(0xA431, ASCII, "F2LX9KQ8P1"),
        pack(0xA433, ASCII, "Apple"),
        pack(0xA434, ASCII, "iPhone 15 Pro back triple camera 6.765mm f/1.78"),
        pack(0xA435, ASCII, "LNS77301822"),
    ]
    gps = [
        pack(0x0000, BYTE, [2, 3, 0, 0]),
        pack(0x0001, ASCII, "N"),
        pack(0x0002, RATIONAL, list(LATITUDE)),
        pack(0x0003, ASCII, "E"),
        pack(0x0004, RATIONAL, list(LONGITUDE)),
        pack(0x0005, BYTE, [0]),
        pack(0x0006, RATIONAL, [(3412, 100)]),
        pack(0x0007, RATIONAL, [(16, 1), (42, 1), (700, 100)]),
        pack(0x000C, ASCII, "K"),
        pack(0x000D, RATIONAL, [(37, 100)]),
        pack(0x0010, ASCII, "T"),
        pack(0x0011, RATIONAL, [(28150, 100)]),
        pack(0x0012, ASCII, "WGS-84"),
        pack(0x001B, UNDEFINED, b"ASCII\0\0\0GPS"),
        pack(0x001D, ASCII, "2026:08:14"),
    ]

    def thumb_entries(offset):
        return [
            pack(0x0103, SHORT, [6]),
            pack(0x011A, RATIONAL, [(72, 1)]),
            pack(0x011B, RATIONAL, [(72, 1)]),
            pack(0x0128, SHORT, [2]),
            pack(0x0201, LONG, [offset]),
            pack(0x0202, LONG, [len(thumbnail)]),
        ]

    # Two passes: the first measures, the second fills in the real offsets.
    def assemble(exif_at, gps_at, ifd1_at, thumb_at):
        head = zeroth + [pack(0x8769, LONG, [exif_at]), pack(0x8825, LONG, [gps_at])]
        return (build_ifd(head, 8, ifd1_at)
                + build_ifd(exif, exif_at)
                + build_ifd(gps, gps_at)
                + build_ifd(thumb_entries(thumb_at), ifd1_at)
                + thumbnail)

    measured = assemble(0, 0, 0, 0)
    ifd0_size = len(build_ifd(zeroth + [pack(0x8769, LONG, [0]), pack(0x8825, LONG, [0])], 8, 0))
    exif_at = 8 + ifd0_size
    gps_at = exif_at + len(build_ifd(exif, exif_at))
    ifd1_at = gps_at + len(build_ifd(gps, gps_at))
    thumb_at = ifd1_at + len(build_ifd(thumb_entries(0), ifd1_at))
    body = assemble(exif_at, gps_at, ifd1_at, thumb_at)
    # The offsets are all 4-byte inline values, so filling them in cannot have
    # moved anything. If it did, every pointer after it would be wrong.
    assert len(measured) == len(body)
    # The IFDs start at offset 8, right after the TIFF header itself.
    return b"Exif\0\0" + b"MM\x00\x2a" + struct.pack(">I", 8) + body


def photo(width, height, title):
    """A picture that looks enough like a photo to judge a thumbnail by."""
    image = Image.new("RGB", (width, height), (24, 32, 48))
    draw = ImageDraw.Draw(image)
    for y in range(height):
        shade = y / height
        draw.line([(0, y), (width, y)],
                  fill=(int(28 + 200 * shade ** 1.6), int(38 + 120 * shade ** 2),
                        int(70 + 60 * shade ** 3)))
    draw.ellipse([width * 0.52, height * 0.30, width * 0.76, height * 0.30 + width * 0.24],
                 fill=(255, 226, 150))
    roofline = [(0, height * 0.70)]
    for i, step in enumerate([0.62, 0.74, 0.58, 0.80, 0.66]):
        roofline.append((width * (i + 1) / 5.0, height * step))
    roofline += [(width, height), (0, height)]
    draw.polygon(roofline, fill=(18, 22, 34))
    for i in range(26):
        x = width * (0.05 + 0.9 * ((i * 7919 % 97) / 97.0))
        y = height * (0.74 + 0.22 * ((i * 6151 % 89) / 89.0))
        draw.rectangle([x, y, x + width * 0.012, y + height * 0.010], fill=(255, 214, 120))
    draw.text((width * 0.04, height * 0.04), title, fill=(255, 255, 255))
    return image


def write_jpeg_with_exif(path, image, block):
    body = BytesIO()
    image.save(body, "JPEG", quality=88)
    raw = body.getvalue()
    assert raw[:2] == b"\xff\xd8"
    # Straight after SOI, before the JFIF APP0 that Pillow writes.
    segment = b"\xff\xe1" + struct.pack(">H", len(block) + 2) + block
    with open(path, "wb") as out:
        out.write(raw[:2] + segment + raw[2:])


def write_png_with_metadata(path, image, block):
    body = BytesIO()
    image.save(body, "PNG")
    raw = body.getvalue()
    signature, rest = raw[:8], raw[8:]

    def chunk(kind, data):
        return (struct.pack(">I", len(data)) + kind + data
                + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF))

    extra = (chunk(b"eXIf", block[6:])
             + chunk(b"tEXt", b"Author\0A. Photographer")
             + chunk(b"tEXt", b"Comment\0Taken on the balcony at home")
             + chunk(b"tIME", struct.pack(">HBBBBB", 2026, 8, 14, 16, 42, 7)))
    # Chunks go after IHDR, which is the first 25 bytes after the signature.
    with open(path, "wb") as out:
        out.write(signature + rest[:25] + extra + rest[25:])


def main(directory):
    os.makedirs(directory, exist_ok=True)
    picture = photo(1200, 1600, "gps-photo.jpg")

    thumbnail = BytesIO()
    small = picture.copy()
    small.thumbnail((160, 213))
    small.save(thumbnail, "JPEG", quality=70)
    block = exif_block(thumbnail.getvalue())

    write_jpeg_with_exif(os.path.join(directory, "gps-photo.jpg"), picture, block)
    write_png_with_metadata(os.path.join(directory, "tagged.png"),
                            photo(900, 1200, "tagged.png"), block)
    photo(1200, 1600, "plain.jpg").save(
        os.path.join(directory, "plain.jpg"), "JPEG", quality=88)

    for name in ("gps-photo.jpg", "tagged.png", "plain.jpg"):
        full = os.path.join(directory, name)
        print("%-16s %8d bytes" % (name, os.path.getsize(full)))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "build/test-photos")
