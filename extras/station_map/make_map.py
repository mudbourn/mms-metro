#!/usr/bin/env python3
import json
import math
import struct
import subprocess
import zlib
from pathlib import Path

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parent.parent / "src/main/resources/assets/mms_metro"
TEXTURES = ASSETS / "textures/station_map"
SIZE = 1600
SMALLER_SIZES = (800, 400)
LEGEND_STYLE = "circles-sm"
HIDE_CREDIT = "drawbox=x=1215:y=1525:w=385:h=40:color=black:t=fill"
LABEL_WIDTH = 240
LABEL_HEIGHT = 48
LABEL_GAP = 6
LABEL_DISTANCES = range(70, 291, 4)
LABEL_ANGLES = range(0, 360, 5)
LEADER_WIDTH = 6
STATION_RADIUS = 18
TRANSFER_RADIUS = 28
LINE_PENALTY = 2
NAME_PENALTY = 60
RING_SIZE = 128
SOLID_SIZE = 4


def ffmpeg(*arguments):
    command = ["ffmpeg", "-v", "error", "-y", *arguments]

    return subprocess.run(command, check=True, stdout=subprocess.PIPE).stdout


def write_png(path, size, pixels):
    def chunk(kind, data):
        checksum = zlib.crc32(kind + data)

        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", checksum)

    rows = b"".join(b"\0" + pixels[y * size * 4:(y + 1) * size * 4] for y in range(size))
    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)

    path.write_bytes(
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(rows, 9))
        + chunk(b"IEND", b"")
    )


def write_textures():
    TEXTURES.mkdir(parents=True, exist_ok=True)

    source = str(HERE / "map.png")
    for size in (SIZE, *SMALLER_SIZES):
        target = str(TEXTURES / f"map_{size}.png")
        filters = f"{HIDE_CREDIT},scale={size}:{size}:flags=area"
        ffmpeg("-i", source, "-vf", filters, "-pix_fmt", "rgb24", target)

    ring = bytearray()
    middle = (RING_SIZE - 1) / 2
    for y in range(RING_SIZE):
        for x in range(RING_SIZE):
            distance = math.hypot(x - middle, y - middle)
            alpha = min(1, max(0, 6.5 - abs(distance - 55)))
            ring += bytes((255, 255, 255, round(alpha * 255)))
    write_png(TEXTURES / "ring.png", RING_SIZE, bytes(ring))

    write_png(TEXTURES / "solid.png", SOLID_SIZE, b"\xff" * SOLID_SIZE * SOLID_SIZE * 4)

    for name in ("ring", *(f"map_{size}" for size in (SIZE, *SMALLER_SIZES))):
        meta = {"texture": {"blur": True, "clamp": True}}
        (TEXTURES / f"{name}.png.mcmeta").write_text(json.dumps(meta, indent=2) + "\n")


def ink_tables():
    arguments = ["-i", str(HERE / "map.png"), "-vf", HIDE_CREDIT, "-f", "rawvideo", "-pix_fmt", "rgb24", "-"]
    pixels = ffmpeg(*arguments)
    drawn = [[0] * (SIZE + 1)]
    white = [[0] * (SIZE + 1)]
    for y in range(SIZE):
        drawn_row = [0]
        white_row = [0]
        for x in range(SIZE):
            at = (y * SIZE + x) * 3
            color = pixels[at:at + 3]
            drawn_row.append(drawn_row[-1] + (max(color) > 24))
            white_row.append(white_row[-1] + (min(color) > 90))
        drawn.append([total + above for total, above in zip(drawn_row, drawn[-1])])
        white.append([total + above for total, above in zip(white_row, white[-1])])

    return drawn, white


def ink_inside(table, left, top, right, bottom):
    return table[bottom][right] - table[top][right] - table[bottom][left] + table[top][left]


def leader_cost(drawn, white, start, x, y, label_x, label_y):
    length = math.hypot(label_x - x, label_y - y)
    half = LEADER_WIDTH // 2
    cost = 0
    for step in range(start + half, int(length), half):
        at_x = round(x + (label_x - x) * step / length)
        at_y = round(y + (label_y - y) * step / length)
        box = (at_x - half, at_y - half, at_x + half, at_y + half)
        cost += LINE_PENALTY * (ink_inside(drawn, *box) > 0)
        cost += NAME_PENALTY * (ink_inside(white, *box) > 0)

    return cost


def place_label(drawn, white, radius, x, y):
    best = None
    for distance in LABEL_DISTANCES:
        for angle in LABEL_ANGLES:
            label_x = round(x + distance * math.cos(math.radians(angle)) * 1.2)
            label_y = round(y + distance * math.sin(math.radians(angle)))
            left = label_x - LABEL_WIDTH // 2 - LABEL_GAP
            right = label_x + LABEL_WIDTH // 2 + LABEL_GAP
            top = label_y - LABEL_HEIGHT // 2 - LABEL_GAP
            bottom = label_y + LABEL_HEIGHT // 2 + LABEL_GAP
            if left < 0 or top < 0 or right > SIZE or bottom > SIZE:
                continue

            near_x = max(left, min(x, right))
            near_y = max(top, min(y, bottom))
            if math.hypot(near_x - x, near_y - y) < radius:
                continue

            ink = ink_inside(drawn, left, top, right, bottom)
            score = ink * 10 + leader_cost(drawn, white, radius, x, y, label_x, label_y) + distance
            if best is None or score < best[0]:
                best = (score, label_x, label_y, ink)

    return best[1:]


def write_stations():
    source = json.loads((HERE / "map.json").read_text())
    cell = SIZE / source["global"]["map_size"]
    drawn, white = ink_tables()
    stations = []
    for column, rows in source["stations"].items():
        for row, station in rows.items():
            if station.get("style") == LEGEND_STYLE:
                continue

            x = round(int(column) * cell)
            y = round(int(row) * cell)
            radius = TRANSFER_RADIUS if station.get("transfer") else STATION_RADIUS
            label_x, label_y, ink = place_label(drawn, white, radius, x, y)
            if ink:
                print(f"{station['name']}: the label covers {ink} drawn pixels")
            stations.append({
                "name": station["name"],
                "x": x,
                "y": y,
                "radius": radius,
                "label_x": label_x,
                "label_y": label_y,
            })

    stations.sort(key=lambda station: station["name"])
    target = ASSETS / "station_map/stations.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps({"size": SIZE, "stations": stations}, indent=2) + "\n")
    print(f"{len(stations)} stations")


write_textures()
write_stations()
