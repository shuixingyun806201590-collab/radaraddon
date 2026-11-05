#!/usr/bin/env python3
"""Build the SeaRAM launcher-only pixel atlas; keep the original CIWS atlas intact.

Requires Pillow. Run from any directory. Rectangle coordinates exclude the one
pixel edge extrusion; each face must use its named region, not the whole atlas.
"""
from __future__ import annotations

import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path

from PIL import Image, ImageDraw


SIZE = 128
REGIONS = {
    "shell_side": (2, 2, 32, 16),
    "shell_top": (2, 22, 32, 24),
    "shell_front": (38, 2, 24, 16),
    "shell_rear": (66, 2, 24, 16),
    "bevel": (38, 22, 32, 3),
    "vent": (38, 30, 14, 8),
    "cap": (56, 30, 8, 8),
    "rim": (68, 30, 8, 8),
    "dark": (80, 30, 4, 4),
    "metal": (88, 30, 8, 8),
    "warning": (100, 30, 12, 3),
}
USAGE = {
    "shell_side": "Long launcher side; horizontal lower reinforcement and a short service seam.",
    "shell_top": "Launcher roof; quiet broad paint with one local service joint.",
    "shell_front": "Surrounding front plate. Eleven 4-3-4 covers are separate geometry.",
    "shell_rear": "Rear service panel; two fastening points and a shallow access seam.",
    "bevel": "Long narrow chamfer or return; keep the long UV axis along the edge.",
    "vent": "Small recessed ventilation insert; three horizontal slots.",
    "cap": "Opaque pale cover face; disk/octagon silhouette comes from mesh geometry.",
    "rim": "Opaque metal ring material; ring opening is mesh geometry, not a painted black disk.",
    "dark": "Recess/interior or small gasket, not the loaded front cover.",
    "metal": "Small exposed trunnion/fastener/edge material.",
    "warning": "Single small yellow/charcoal caution strip; do not repeat across large surfaces.",
}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def collect_palette(source: Path):
    original = Image.open(source).convert("RGBA")
    pixels = (original.get_flattened_data() if hasattr(original, "get_flattened_data")
              else original.getdata())
    counts = Counter(rgb[:3] for rgb in pixels
                     if rgb[3] == 255 and max(rgb[:3]) - min(rgb[:3]) <= 12)
    # Select the most frequent *existing* color in each functional gray band.
    # The four shell tones are not computed tints or samples from reference photos.
    bands = {"seam": (100, 130), "shadow": (150, 175),
             "base": (180, 200), "light": (201, 225), "dark": (0, 60)}
    colors, provenance = {}, {}
    for name, (lo, hi) in bands.items():
        candidates = [(count, rgb) for rgb, count in counts.items()
                      if lo <= sum(rgb) / 3 <= hi]
        if not candidates:
            raise ValueError(f"No original opaque gray color in {name} band {lo}..{hi}")
        count, rgb = max(candidates)
        colors[name] = (*rgb, 255)
        provenance[name] = {"rgba": list(colors[name]), "hex": "#%02x%02x%02x" % rgb,
                            "source_opaque_pixel_count": count,
                            "mean_rgb_selection_band": [lo, hi]}
    colors["warning"] = (186, 170, 88, 255)
    provenance["warning"] = {"rgba": list(colors["warning"]), "hex": "#baaa58",
                              "source": "new small functional caution accent"}
    return original.size, colors, provenance


def paint(name: str, width: int, height: int, c: dict) -> Image.Image:
    im = Image.new("RGBA", (width, height), c["base"])
    d = ImageDraw.Draw(im)

    def line(coords, tone):
        d.line(coords, fill=c[tone], width=1)

    def screw(x, y):
        # One dark head and one adjacent receiving highlight, at actual panel corners.
        d.point((x, y), fill=c["seam"])
        d.point((x, y + 1), fill=c["light"])

    if name == "shell_side":
        line((2, 0, 29, 0), "light")
        line((0, 15, 31, 15), "shadow")
        line((3, 10, 28, 10), "light")
        line((3, 11, 28, 11), "shadow")
        line((25, 4, 25, 8), "shadow")
        screw(4, 4)
        screw(28, 13)
    elif name == "shell_top":
        line((1, 0, 30, 0), "light")
        line((0, 1, 0, 22), "shadow")
        line((4, 18, 27, 18), "shadow")
        line((4, 19, 12, 19), "light")
        screw(4, 20)
        screw(27, 20)
    elif name == "shell_front":
        line((2, 0, 21, 0), "light")
        line((0, 1, 0, 14), "shadow")
        line((23, 1, 23, 14), "shadow")
        line((1, 15, 22, 15), "shadow")
        # The front remains quiet so the separate pale covers dominate.
    elif name == "shell_rear":
        line((2, 0, 21, 0), "light")
        line((0, 15, 23, 15), "shadow")
        line((5, 4, 18, 4), "shadow")
        line((5, 4, 5, 11), "shadow")
        line((5, 12, 18, 12), "light")
        line((18, 5, 18, 11), "shadow")
        screw(3, 3)
        screw(20, 11)
    elif name == "bevel":
        line((0, 0, 31, 0), "light")
        line((0, 2, 31, 2), "shadow")
    elif name == "vent":
        d.rectangle((0, 0, 13, 7), fill=c["shadow"])
        for y in (1, 3, 5):
            line((2, y, 11, y), "dark")
            line((2, y + 1, 11, y + 1), "seam")
        line((1, 7, 12, 7), "base")
    elif name == "cap":
        # Geometry clips this face to a cover disk; no artificial black outline.
        line((2, 1, 5, 1), "light")
        line((1, 6, 6, 6), "shadow")
    elif name == "rim":
        d.rectangle((0, 0, 7, 7), fill=c["shadow"])
        line((0, 0, 7, 0), "base")
        line((0, 7, 7, 7), "seam")
    elif name == "dark":
        d.rectangle((0, 0, 3, 3), fill=c["dark"])
    elif name == "metal":
        d.rectangle((0, 0, 7, 7), fill=c["seam"])
        line((0, 0, 7, 0), "shadow")
        line((1, 1, 5, 1), "base")
        line((0, 7, 7, 7), "dark")
    elif name == "warning":
        for y in range(height):
            for x in range(width):
                d.point((x, y), fill=c["warning"] if (x + y) % 6 < 3 else c["dark"])
    else:
        raise ValueError(name)
    return im


def extrude(atlas: Image.Image, tile: Image.Image, x: int, y: int):
    """Copy each edge and corner by one pixel, without blur or resampling."""
    w, h = tile.size
    atlas.paste(tile, (x, y))
    atlas.paste(tile.crop((0, 0, w, 1)), (x, y - 1))
    atlas.paste(tile.crop((0, h - 1, w, h)), (x, y + h))
    atlas.paste(tile.crop((0, 0, 1, h)), (x - 1, y))
    atlas.paste(tile.crop((w - 1, 0, w, h)), (x + w, y))
    for dx, sx in ((-1, 0), (w, w - 1)):
        for dy, sy in ((-1, 0), (h, h - 1)):
            atlas.putpixel((x + dx, y + dy), tile.getpixel((sx, sy)))


def main():
    here = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=here.parent / "source/src/main/resources/assets/radaraddon/textures/entities/jin_fang_pao_shi_ti_.png")
    parser.add_argument("--output-dir", type=Path, default=here)
    args = parser.parse_args()
    before = sha256(args.source)
    source_size, colors, provenance = collect_palette(args.source)
    atlas = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    occupied = set()
    records = {}
    for name, (x, y, w, h) in REGIONS.items():
        padded = {(px, py) for px in range(x - 1, x + w + 1)
                  for py in range(y - 1, y + h + 1)}
        assert not (padded & occupied), f"Overlapping padded UV region: {name}"
        assert all(0 <= px < SIZE and 0 <= py < SIZE for px, py in padded)
        occupied.update(padded)
        tile = paint(name, w, h, colors)
        assert tile.getextrema()[3] == (255, 255), f"Transparent pixels in {name}"
        if name.startswith("shell_") or name == "bevel":
            data = tile.get_flattened_data() if hasattr(tile, "get_flattened_data") else tile.getdata()
            assert set(data) <= {colors[k] for k in ("seam", "shadow", "base", "light")}
        extrude(atlas, tile, x, y)
        # Half-open bounds match atlas pixel coordinates; safe UVs are texel centers.
        records[name] = {"rect": [x, y, w, h], "uv": [x, y, x + w, y + h],
                         "normalized_uv": [x / SIZE, y / SIZE, (x + w) / SIZE, (y + h) / SIZE],
                         "safe_normalized_uv": [(x + .5) / SIZE, (y + .5) / SIZE,
                                                (x + w - .5) / SIZE, (y + h - .5) / SIZE],
                         "padding_px": 1, "usage": USAGE[name]}
        for px, py in padded:
            clamped = (min(max(px - x, 0), w - 1), min(max(py - y, 0), h - 1))
            assert atlas.getpixel((px, py)) == tile.getpixel(clamped), f"Bad edge extrusion: {name}"
    args.output_dir.mkdir(parents=True, exist_ok=True)
    atlas.save(args.output_dir / "searam_module.png")
    atlas.resize((SIZE * 8, SIZE * 8), Image.Resampling.NEAREST).save(args.output_dir / "searam_module_8x.png")
    assert before == sha256(args.source), "Source atlas was modified"
    manifest = {"schema_version": 1, "texture": "searam_module.png", "size": [SIZE, SIZE],
                "coordinate_system": "top-left origin; x right, y down; rect=[x,y,width,height]; uv=[u0,v0,u1,v1] half-open pixel bounds",
                "sampling": "nearest; use per-face named UV rectangles; no whole-atlas repetition",
                "source_atlas": {"file": args.source.name, "size": list(source_size), "sha256": before,
                                 "modified": False, "selection": "opaque pixels, RGB channel spread <=12"},
                "palette": provenance, "shell_tones": ["seam", "shadow", "base", "light"],
                "regions": records,
                "checks": {"regions": len(REGIONS), "opaque_regions": True, "no_padding_overlap": True,
                           "exact_one_pixel_edge_extrusion": True, "shell_uses_four_source_tones_only": True,
                           "source_unchanged": True, "random_noise": False, "antialiasing": False}}
    (args.output_dir / "UVregions.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"texture": str(args.output_dir / "searam_module.png"),
                      "sha256": sha256(args.output_dir / "searam_module.png"),
                      "source_sha256": before, "regions": len(REGIONS), "checks": "PASS"}, indent=2))


if __name__ == "__main__":
    main()
