"""Create the original, non-musical, single-blast referee whistle used to signal an assault."""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import numpy as np

ROOT = Path(__file__).resolve().parents[4] / "src/main/resources/assets/radaraddon"
ASSET = ROOT / "sounds/assault_whistle.ogg"
RATE = 48000


def ffmpeg():
    exe = shutil.which("ffmpeg")
    if not exe:
        from imageio_ffmpeg import get_ffmpeg_exe
        exe = get_ffmpeg_exe()
    return [exe, "-hide_banner", "-loglevel", "error"]


def blast():
    # Pressure bends the two cavities together. The pea interrupts the air jet irregularly.
    rng = np.random.default_rng(1229)
    t = np.arange(round(1.15 * RATE)) / RATE
    air = rng.standard_normal(t.size)
    turbulence = np.interp(t, np.arange(142) / 120, rng.normal(0, 1, 142))
    pressure = np.minimum(np.clip((t - .012) / .045, 0, 1), np.clip((.94 - t) / .115, 0, 1))
    flutter = np.cumsum((36 + 5 * turbulence + 7 * np.sin(22 * t)) * (2 * np.pi / RATE))
    valve = .36 + .64 * (.5 + .5 * np.sin(flutter)) ** .45
    carrier = 1785 + pressure * 275 + turbulence * 17 + 19 * np.cos(flutter)
    angle = np.cumsum(carrier * (2 * np.pi / RATE))
    upper = np.cumsum((carrier * 1.22 + 47 + turbulence * 21) * (2 * np.pi / RATE))
    rasp = np.diff(air, prepend=0) * .023
    signal = pressure * (valve * (.64 * np.sin(angle) + .37 * np.sin(upper) + .08 * np.sin(2 * angle)) + rasp)
    for delay, gain in [(33, .105), (74, .064), (142, .039)]:
        signal += gain * np.roll(signal, int(RATE * delay / 1000))
    signal *= np.clip((1.15 - t) / .06, 0, 1)
    return (.61 * signal / np.max(np.abs(signal))).astype("<f4")


def check():
    meta = json.loads((ROOT / "sounds.json").read_text(encoding="utf8"))["assault_whistle"]["sounds"]
    assert meta == [{"name": "radaraddon:assault_whistle", "stream": False, "attenuation_distance": 132}]
    data = ASSET.read_bytes()
    info = data.index(b"\x01vorbis")
    assert data[:4] == b"OggS" and data[info + 11] == 1
    assert int.from_bytes(data[info + 12:info + 16], "little") == RATE
    decoded = subprocess.check_output(ffmpeg() + ["-i", str(ASSET), "-f", "f32le", "pipe:1"])
    samples = np.frombuffer(decoded, dtype="<f4")
    peak, rms = np.max(np.abs(samples)), np.sqrt(np.mean(samples ** 2))
    assert np.isfinite(samples).all() and .4 < peak < .88 and .08 < rms < .28
    assert 1.14 <= len(samples) / RATE <= 1.16 and np.max(np.abs(samples[-300:])) < .01
    print(f"whistle mono {RATE} Hz {len(samples) / RATE:.3f}s peak {peak:.3f} RMS {rms:.3f} {len(data)} bytes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    if not parser.parse_args().check:
        subprocess.run(ffmpeg() + ["-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "pipe:0", "-c:a",
                                   "libvorbis", "-q:a", "5", "-y", str(ASSET)], input=blast().tobytes(), check=True)
    check()
