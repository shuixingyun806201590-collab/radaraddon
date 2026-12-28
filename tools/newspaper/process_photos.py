"""Offline print run for Channel 07. Python 3.10+, Pillow >= 10.1, NumPy >= 1.24.

python tools/newspaper/process_photos.py --originals originals --sheet build/contact_sheet.png
python tools/newspaper/process_photos.py --download --check

No runtime filtering or image generation. The two fictional plates are project art.
The opt-in downloader verifies the exact credited scan before storing it.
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
SIZE = 176, 110
COUNT = 44
ART = {4, 5}
# The two end stops sample the carbon rule and the warm newsprint stock.
INK = [(31, 36, 33), (64, 66, 60), (101, 101, 92), (139, 137, 124),
       (180, 177, 160), (222, 218, 202)]
NEAREST = '{"texture":{"blur":false,"clamp":true}}\n'
Y, X = np.indices(SIZE[::-1])
BAYER = np.array([[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]])
DOT = (BAYER[Y % 4, X % 4] + 0.5) / 16 - 0.5


def original(row, folder, download):
    path = folder / row["file"]
    if not path.is_file() and row["id"] in ART:
        path = ORIGINALS / row["file"]
    if not path.is_file() and download and row["id"] not in ART:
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
        frame = ImageOps.exif_transpose(src)
        if "crop" in row:
            w, h = frame.size
            a, b, c, d = row["crop"]
            frame = frame.crop((round(a*w), round(b*h), round(c*w), round(d*h)))
        gray = ImageOps.grayscale(frame.convert("RGB"))
        # Fit is a crop at constant scale. All ten GUI apertures have this same ratio.
        gray = ImageOps.fit(gray, SIZE, method=Image.Resampling.LANCZOS,
                            centering=tuple(row.get("center", (0.5, 0.5))))
    gray = np.asarray(gray.filter(ImageFilter.UnsharpMask(1.0, 92, 3)), dtype=float)
    lo, hi = np.percentile(gray, (0.65, 99.45))
    if hi - lo < 15:
        raise ValueError(f"Blank scan: {path}")
    t = np.clip((gray-lo)/(hi-lo), 0, 1) ** row.get("gamma", 0.94)
    t = 0.73*t + 0.27*t*t*(3-2*t)
    # Jitter only the dot threshold, never add intermediate colours to the six inks.
    dust = np.random.default_rng(7000 + row["id"]).normal(0, 0.047, t.shape)
    levels = len(INK)-1
    index = np.clip(np.floor(t*levels + 0.5 + DOT*0.86 + dust), 0, levels).astype("uint8")
    tile = Image.fromarray(index)
    tile.putpalette([channel for color in INK for channel in color])
    return tile


def contact(tiles, dest):
    # All metadata stays outside the game. No smoothing, including on this index.
    w, h = SIZE[0]*2, SIZE[1]*2
    col, gap, margin = 4, 20, 34
    width = margin*2+col*w+(col-1)*gap
    height = margin*2+89+((len(tiles)+col-1)//col)*(h+47)
    sheet = Image.new("RGB", (width, height), "#e7e3d5")
    d = ImageDraw.Draw(sheet)
    ink, red = "#202722", "#963629"
    title = ImageFont.load_default(size=32)
    small = ImageFont.load_default(size=16)
    d.text((margin, margin), "CHANNEL 07    /    THE HOME FRONT DAILY", font=title, fill=ink)
    d.text((width-margin, margin+12), "42 ARCHIVES   +   2 ILLUSTRATIONS     /     176 x 110    /    6 TONES",
           font=small, fill=red, anchor="ra")
    for y, line in ((52, 4), (59, 1)):
        d.line((margin, margin+y, width-margin, margin+y), fill=ink, width=line)
    for i, (row, tile) in enumerate(tiles):
        x, y = margin+(i%col)*(w+gap), margin+82+(i//col)*(h+47)
        sheet.paste(tile.convert("RGB").resize((w, h), Image.Resampling.NEAREST), (x, y))
        d.text((x, y+h+8), f"{row['id']:02d}   {row['label']}", font=small, fill=ink)
        d.text((x+w, y+h+8), "AI ART" if row["id"] in ART else "PD", font=small, fill=red, anchor="ra")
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
    if [r["id"] for r in rows] != list(range(1, COUNT+1)):
        raise ValueError("Expected a continuous plate series")
    tiles, fingerprints = [], set()
    for row in rows:
        unit = row["id"] in ART
        if unit and row["license"] != "AI-generated illustration":
            raise ValueError("Fictional equipment must be marked as illustration")
        if not row["source"] or not row["rights"] or (not unit and row["license"] not in ("Public Domain", "CC0")):
            raise ValueError(f"Unreviewed rights for {row['id']}")
        tile = process(original(row, args.originals, args.download), row)
        pixels = tile.convert("RGB").tobytes()
        fingerprints.add(hashlib.sha256(pixels).hexdigest())
        dest = args.output / f"{row['id']:02d}.png"
        if args.check:
            if Path(str(dest) + ".mcmeta").read_text(encoding="utf-8") != NEAREST:
                raise ValueError(f"Sampling configuration changed: {dest}")
            with Image.open(dest) as stored:
                if stored.size != SIZE or stored.convert("RGB").tobytes() != pixels:
                    raise ValueError(f"Stale print {dest}")
        tiles.append((row, tile))
    if len(fingerprints) != COUNT:
        raise ValueError("Repeated print")
    if not args.check:
        args.output.mkdir(parents=True, exist_ok=True)
        for row, tile in tiles:
            asset = args.output / f"{row['id']:02d}.png"
            tile.save(asset, bits=4, optimize=True)
            Path(str(asset)+".mcmeta").write_text(NEAREST, encoding="utf-8", newline="\n")
        contact(tiles, args.sheet)
    print("Channel 07 OK: 42 PD photos, 2 original illustrations, 44 unique 176x110 plates")


if __name__ == "__main__":
    main()
