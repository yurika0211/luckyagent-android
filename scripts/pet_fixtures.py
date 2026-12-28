"""Build the original geometric pet and two import fixtures with Python 3."""
import binascii
import json
import math
from pathlib import Path
import struct
import sys
import zipfile
import zlib

SIZE = 96
ACTIONS = {"idle": 5, "running-left": 10, "running-right": 10,
           "jumping": 10, "failed": 6, "waiting": 5, "running": 6,
           "waving": 8, "review": 6}


def png(width, height, rows):
    def chunk(kind, data):
        return (struct.pack(">I", len(data)) + kind + data +
                struct.pack(">I", binascii.crc32(kind + data)))

    pixels = b"".join(b"\0" + row for row in rows)
    return (b"\x89PNG\r\n\x1a\n" +
            chunk(b"IHDR", struct.pack(">2I5B", width, height, 8, 6, 0, 0, 0)) +
            chunk(b"IDAT", zlib.compress(pixels, 9)) + chunk(b"IEND", b""))


def tile(style, step, action):
    # Polar silhouettes with a contrasting rim stay legible on both themes.
    phase = math.tau * step / 6
    turn = {"running": phase, "waving": math.sin(phase) * .55,
            "running-left": -phase, "running-right": phase}.get(action, 0)
    bounce = {"jumping": -14 * math.sin(phase * .5), "failed": 6,
              "waiting": 0}.get(action, math.sin(phase) * 2)
    shift = {"running-left": -4, "running-right": 4,
             "failed": math.sin(phase) * 5}.get(action, 0)
    petals, primary, light = {
        "builtin": (4, (10, 126, 96), (110, 234, 159)),
        "demo.star": (5, (105, 58, 179), (240, 164, 255)),
        "demo.sun": (9, (206, 78, 32), (255, 209, 68)),
    }[style]
    if action == "failed":
        primary, light = (172, 59, 60), (254, 163, 136)
    elif action == "waiting":
        primary, light = (185, 103, 12), (254, 217, 101)
    elif action == "review":
        primary, light = (31, 95, 160), (144, 221, 255)
    rows = []
    for j in range(SIZE):
        row = bytearray()
        y = j - 48 - bounce
        mix = min(1, max(0, (y + 32) / 64))
        color = bytes(round(a * mix + b * (1 - mix)) for a, b in zip(primary, light))
        for i in range(SIZE):
            x = i - 48 - shift
            r = math.hypot(x, y)
            angle = math.atan2(y, x) - turn
            edge = 26 + 8 * math.cos(petals * angle)
            d = edge - r
            if r < 7:
                row += b"\xff\xff\xea\xff"
            elif d >= 0:
                row += color + b"\xff"
            elif d > -2:
                row += bytes(primary) + b"\xff"
            elif d > -5:
                row += bytes([255, 255, 255, min(255, int((5 + d) * 255))])
            else:
                row += bytes(4)
        rows.append(row)
    return rows


def build(path, identity, name):
    rows, frames, actions = [], [], {}
    for action, fps in ACTIONS.items():
        tiles = [tile(identity, step, action) for step in range(6)]
        first = len(frames)
        for step in range(6):
            frames.append([step * SIZE, len(rows), SIZE, SIZE])
        rows.extend(b"".join(line) for line in zip(*tiles))
        actions[action] = dict(frames=list(range(first, first + 6)), fps=fps,
                               loop=action not in ("failed", "jumping", "waving"))
    atlas = dict(width=SIZE * 6, height=len(rows))
    manifest = dict(schemaVersion=1, id=identity, displayName=name, version=1,
                    license="CC0", source="LuckyAgent geometric demo", atlas=atlas,
                    frames=frames, animations=actions, neutral=0)
    path.parent.mkdir(exist_ok=True, parents=True)
    with zipfile.ZipFile(path, "w") as archive:
        for filename, data in (
            ("manifest.json", json.dumps(manifest).encode()),
            ("spritesheet.png", png(atlas["width"], atlas["height"], rows)),
            ("icon.png", png(SIZE, SIZE, tile(identity, 0, "idle"))),
        ):
            archive.writestr(zipfile.ZipInfo(filename), data)


if __name__ == "__main__":
    output = Path(sys.argv[1])
    build(output / "clover.luckypet", "builtin", "四叶草")
    build(output / "star.luckypet", "demo.star", "紫星")
    build(output / "sun.luckypet", "demo.sun", "暖阳")
