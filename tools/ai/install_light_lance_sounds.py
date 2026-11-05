#!/usr/bin/env python3
"""LANCE-1: convert the art hand-off lance sounds to Minecraft mono OGG.

Source: origin/art/cbc-light-lance-20261106 docs/ai/assets/cbc_light_lance_20261106/laser_*_ready/start/loop.wav
(GPT-trimmed from the game Forts). User 11-06: use them directly, internal server only, the mod is not published.
Stereo files are down-mixed to mono so Minecraft applies 3D distance attenuation. No resampling of timing:
charge 3.5 s, fire_loop 3.573 s (cross-faded loop), stop starts ~10 ms in, impact plays at the hit point.
The overload beep has no source in the hand-off and stays synthesised (gen_light_lance_placeholder_sounds.py).

Run: python tools/ai/install_light_lance_sounds.py [--ref origin/art/cbc-light-lance-20261106]
"""
import argparse
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ART = "docs/ai/assets/cbc_light_lance_20261106"
OUT = ROOT / "src/main/resources/assets/radaraddon/sounds/light_lance"
MAP = {"charge": "laser_charge_ready", "fire_start": "laser_fire_start", "fire_loop": "laser_fire_loop",
       "stop": "laser_stop_ready", "impact": "laser_impact_ready"}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--ref", default="origin/art/cbc-light-lance-20261106")
    a = ap.parse_args()
    if not shutil.which("ffmpeg"):
        raise SystemExit("ffmpeg required")
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as d:
        for name, src in MAP.items():
            wav = Path(d) / f"{src}.wav"
            wav.write_bytes(subprocess.run(["git", "-C", str(ROOT), "show", f"{a.ref}:{ART}/{src}.wav"],
                                           check=True, capture_output=True).stdout)
            dst = OUT / f"{name}.ogg"
            subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(wav), "-ac", "1", "-c:a", "libvorbis",
                            "-q:a", "5", "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact", str(dst)],
                           check=True)
            print("wrote", dst.relative_to(ROOT), "<-", src)
    return 0


if __name__ == "__main__":
    sys.exit(main())
