"""Print the twenty Channel 07 plates from credited originals. Requires Pillow and NumPy.

From the project root:
  python tools/newspaper/process_photos.py --originals /path/to/originals --sheet build/contact_sheet.png
  python tools/newspaper/process_photos.py --download --check

The two gameplay frames are checked in. Historical downloads are opt-in and hash-checked.
Use the offline originals bundle if an archive has revised a scan. No illustrated fallback.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import urllib.request

import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageOps, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
CREDITS = ROOT / "docs/newspaper/credits.json"
ORIGINALS = Path(__file__).parent / "originals"
TEXTURES = ROOT / "src/main/resources/assets/radaraddon/textures/gui/dispatch"
SIZE = 640, 400
# Indexed warm stock keeps PNG sizes predictable even with the screen and grain.
PALETTE = [v for k in np.linspace(25, 231, 64).round().astype(int).tolist()
           for v in (k + 5, k + 2, round(0.955 * k))]
Y, X = np.mgrid[:SIZE[1], :SIZE[0]]
R2 = ((X - 320) / 320) ** 2 + ((Y - 200) / 200) ** 2
# Rotate the ruling off both the scan lines and the block grid.
U = (X + Y) * (np.pi / 3.0)
V = (Y - X) * (np.pi / 3.0)
SCREEN = (np.cos(U) + np.cos(V)) * 0.5
PAPER = 1.3 * np.sin(X / 87 + Y / 43) + 0.9 * np.cos(Y / 11 + X / 124) - 5.5 * R2 ** 1.3


def original(row, folder, download):
    path = folder / row["file"]
    if not path.is_file() and row["id"] in (4, 5):
        path = ORIGINALS / row["file"]
    if not path.is_file() and download and row["id"] not in (4, 5):
        url = row["image"]
        if not url.startswith("https://"):
            raise ValueError(url)
        req = urllib.request.Request(url, headers={"User-Agent": "Channel07Archive/1.0 (public domain photo reproduction)"})
        with urllib.request.urlopen(req, timeout=60) as response:
            data = response.read(50_000_001)
        if len(data) > 50_000_000 or hashlib.sha256(data).hexdigest() != row["sha256"]:
            raise ValueError(f"Archive has changed. Use the credited original for {path.name}")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
    if not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != row["sha256"]:
        raise ValueError(f"Missing or different original: {path}")
    return path


def process(path, row):
    with Image.open(path) as src:
        src = ImageOps.exif_transpose(src)
        if "crop" in row:
            w, h = src.size
            left, top, right, bottom = row["crop"]
            src = src.crop((round(left*w), round(top*h), round(right*w), round(bottom*h)))
        gray = ImageOps.grayscale(src.convert("RGB"))
        frame = ImageOps.fit(gray, SIZE, method=Image.Resampling.LANCZOS,
                             centering=tuple(row.get("center", (0.5, 0.5))))
    # Stretch the scan, suppress extreme highlights, then leave ink in the darkest shadows.
    gray = np.asarray(frame.filter(ImageFilter.UnsharpMask(1.25, 92, 3)), dtype=float)
    lo, hi = np.percentile(gray, (0.6, 99.5))
    if hi - lo < 15:
        raise ValueError(f"Blank or damaged photograph {path}")
    t = np.clip((gray - lo) / (hi - lo), 0, 1)
    t = t ** 0.90
    t = 0.58 * t + 0.42 * t * t * (3 - 2 * t)
    grain = np.random.default_rng(7000 + row["id"]).normal(0, 2.45, t.shape)
    dots = SCREEN * (8 + 22 * 4 * t * (1 - t))
    index = np.clip((7 + 193 * t + dots + PAPER + grain) * (63 / 206), 0, 63)
    result = Image.fromarray(index.round().astype("uint8"))
    result.putpalette(PALETTE)
    return result


def contact(tiles, dest):
    # Captions are outside the photographic plates. No labels are baked into the game.
    margin, gutter, w, h = 44, 22, 448, 280
    sheet = Image.new("RGB", (2 * margin + 4 * w + 3 * gutter, 2 * margin + 90 + 5 * (h + 52)), "#e3dfcf")
    draw = ImageDraw.Draw(sheet)
    ink, red = "#242822", "#983d30"
    title = ImageFont.load_default(size=36)
    small = ImageFont.load_default(size=18)
    draw.text((margin, margin-5), "CHANNEL 07     /     THE HOME FRONT DAILY", font=title, fill=ink)
    draw.text((sheet.width-margin, margin+11), "PHOTO INDEX     01 - 20     /     18 ARCHIVES   +   2 IN-GAME",
              font=small, fill=red, anchor="ra")
    draw.line((margin, margin+54, sheet.width-margin, margin+54), fill=ink, width=4)
    draw.line((margin, margin+61, sheet.width-margin, margin+61), fill=ink, width=1)
    for i, (row, photo) in enumerate(tiles):
        x, y = margin + i % 4 * (w + gutter), margin + 85 + i // 4 * (h + 52)
        sheet.paste(photo.convert("RGB").resize((w, h), Image.Resampling.LANCZOS), (x, y))
        draw.text((x, y+h+9), f"{i+1:02d}   {row['label']}", font=small, fill=ink)
        draw.text((x+w, y+h+9), "IN-GAME" if i+1 in (4, 5) else "PD", font=small, fill=red, anchor="ra")
    dest.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(dest)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--originals", type=Path, default=ROOT / "build/newspaper/originals")
    parser.add_argument("--output", type=Path, default=TEXTURES)
    parser.add_argument("--sheet", type=Path, default=ROOT / "build/newspaper/contact_sheet.png")
    parser.add_argument("--download", action="store_true")
    parser.add_argument("--check", action="store_true", help="Compare pixels without writing game files")
    args = parser.parse_args()
    rows = json.loads(CREDITS.read_text(encoding="utf-8"))
    if [r["id"] for r in rows] != list(range(1, 21)):
        raise ValueError("Need 20 numbered records")
    tiles, fingerprints = [], set()
    for row in rows:
        unit = row["id"] in (4, 5)
        if not row["source"] or not row["rights"] or (not unit and row["license"] not in ("Public Domain", "CC0")):
            raise ValueError(f"Unreviewed rights for {row['id']}")
        tile = process(original(row, args.originals, args.download), row)
        pixels = tile.convert("RGB").tobytes()
        fingerprints.add(hashlib.sha256(pixels).hexdigest())
        dest = args.output / f"{row['id']:02d}.png"
        if args.check:
            with Image.open(dest) as stored:
                if stored.size != SIZE or stored.convert("RGB").tobytes() != pixels:
                    raise ValueError(f"Stale print {dest}")
        tiles.append((row, tile))
    if len(fingerprints) != 20:
        raise ValueError("Repeated print")
    if not args.check:
        args.output.mkdir(parents=True, exist_ok=True)
        for row, tile in tiles:
            tile.save(args.output / f"{row['id']:02d}.png", optimize=True)
        contact(tiles, args.sheet)
    print("Channel 07 OK: 18 archival prints, 2 gameplay frames, 20 unique 640x400 plates")


if __name__ == "__main__":
    main()
