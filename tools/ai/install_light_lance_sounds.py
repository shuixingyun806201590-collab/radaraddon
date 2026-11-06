#!/usr/bin/env python3
"""LANCE-1: convert the art hand-off lance sounds to Minecraft mono OGG.

Source: origin/art/cbc-light-lance-20261106 docs/ai/assets/cbc_light_lance_20261106/laser_*_ready/start/loop.wav
(GPT-trimmed from the game Forts). User 11-06: use them directly, internal server only, the mod is not published.
Stereo files are down-mixed to mono so Minecraft applies 3D distance attenuation. No resampling of timing:
charge 3.5 s, fire_loop 3.573 s (cross-faded loop), stop starts ~10 ms in, impact plays at the hit point.
LANCE-2: the rest of the same raw material (art branch laser_reload_01 / laser_post_fire_01, identical to
origin/art/laser-audio-20261106 forts_laser_audio) is cut into the remaining events instead of synthesis:
  ready    = reload 4.60-5.30 s (final mechanical clunk)          - cooling done, can fire again
  overload = reload 3.70-4.25 s, pitched x1.6 (asetrate)          - once per second in overload
  vent     = post_fire 2.35-3.20 s, pitched x0.85                  - radiator hiss with the first stop smoke (heat >= 0.5)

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
# name: (source wav, start s, end s, pitch factor)
CUTS = {"ready": ("laser_reload_01", 4.60, 5.30, 1.0),
        "overload": ("laser_reload_01", 3.70, 4.25, 1.6),
        "vent": ("laser_post_fire_01", 2.35, 3.20, 0.85)}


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
        for name, (src, t0, t1, pitch) in CUTS.items():
            wav = Path(d) / f"{src}.wav"
            wav.write_bytes(subprocess.run(["git", "-C", str(ROOT), "show", f"{a.ref}:{ART}/{src}.wav"],
                                           check=True, capture_output=True).stdout)
            dst = OUT / f"{name}.ogg"
            af = f"atrim={t0}:{t1},asetpts=PTS-STARTPTS"
            if pitch != 1.0:
                af += f",asetrate=48000*{pitch},aresample=48000"
            af += ",afade=t=in:d=0.01,areverse,afade=t=in:d=0.03,areverse"
            subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(wav), "-af", af, "-ac", "1", "-c:a", "libvorbis",
                            "-q:a", "5", "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact", str(dst)],
                           check=True)
            print("wrote", dst.relative_to(ROOT), "<-", src, t0, t1, "x", pitch)
    return 0


if __name__ == "__main__":
    sys.exit(main())
