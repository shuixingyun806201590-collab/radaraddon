"""Measure the 37.8 s supplied master against the actual 30 fps cut.

Run with no arguments for this project, or pass a WAV and an output JSON path.
Only the decision list is written. The input is not resampled or modified.
"""
import argparse
import hashlib
import json
import wave
from pathlib import Path

import numpy as np


ROOT = Path(__file__).resolve().parents[3]
MASTER = ROOT / "build/promo38-v3/bgm.wav"
OLD_PLAN = ROOT.parent / "director1227-promo38-v3/director_plan.json"
RATE, FPS, END = 48000, 30, 1134
PCM = "7f91856415bcb34440b88bb83f67580ac4c214c76e1bd07c3c550fa3610b4e08"
WINDOW, HOP, LAG = 2048, 240, 4

# Listening regions chosen on this master. Windows select the intended accents
# and avoid cutting on every note. The cut is the measured peak inside each.
# The first regular drum downbeat follows a distinct pickup near 8.68 s.
REGIONS = (
    ("opening_swell", 3.1, 3.56),
    ("march", 8.76, 9.07),
    ("over_shoulder", 10.56, 11.07),
    ("range", 11.86, 12.32),
    ("formation", 13.10, 13.61),
    ("strafing", 14.85, 15.42),
    ("release", 16.07, 16.60),
    ("bomb_follow", 17.22, 17.77),
    ("air_impact", 18.43, 18.90),
    ("gun", 19.48, 20.04),
    ("hit", 20.67, 21.13),
    ("return_fire", 21.71, 22.22),
    ("leap", 22.82, 23.29),
    ("sting", 23.93, 24.39),
    ("slow_fire", 25.03, 25.49),
    ("traverse", 26.70, 27.27),
    ("cookoff", 27.32, 27.76),
    ("call_1", 29.64, 30.20),
    ("call_2", 31.91, 32.35),
    ("call_3", 34.17, 34.65),
)
# Secondary rhythmic landmarks, for in-shot events or alternate shots.
SECONDARY = (
    ("opening_1", 1.67, 2.10), ("opening_2", 5.03, 5.45),
    ("opening_3", 7.48, 7.70), ("pickup", 8.62, 8.75),
    ("drum_1", 9.30, 9.80), ("drum_2", 10.01, 10.37),
    ("drum_3", 11.26, 11.75), ("drum_4", 12.48, 12.94),
    ("drum_5", 13.75, 14.20), ("drum_6", 14.31, 14.80),
    ("drum_7", 15.58, 15.98), ("drum_8", 16.69, 17.13),
    ("drum_9", 17.90, 18.29), ("drum_10", 18.98, 19.37),
    ("drum_11", 20.15, 20.57), ("drum_12", 21.20, 21.62),
    ("drum_13", 22.29, 22.71), ("drum_14", 23.39, 23.81),
    ("drum_15", 24.52, 24.95), ("rise_1", 25.59, 26.03),
    ("rise_2", 26.19, 26.57), ("rise_3", 28.48, 28.93),
    ("echo_1", 30.53, 30.86), ("echo_2", 30.90, 31.20),
    ("echo_3", 33.08, 33.36), ("echo_4", 33.46, 33.82),
    ("final", 36.56, 37.03),
)


def read_pcm(path):
    with wave.open(str(path), "rb") as f:
        if (f.getnchannels(), f.getsampwidth(), f.getframerate(), f.getnframes()) != (
                2, 3, RATE, END * RATE // FPS):
            raise ValueError("Expected the original 37.8 second stereo 48 kHz PCM24 master")
        data = f.readframes(f.getnframes())
    if hashlib.sha256(data).hexdigest() != PCM:
        raise ValueError("Different input. These accent regions are specific to the supplied master")
    raw = np.frombuffer(data, np.uint8).reshape(-1, 2, 3).astype(np.int32)
    signed = (raw[:, :, 2] << 24) | (raw[:, :, 1] << 16) | (raw[:, :, 0] << 8)
    return signed.mean(axis=1) / 2**31


def smooth(x, radius):
    win = np.hanning(2 * radius + 1)
    return np.convolve(x, win / win.sum(), "same")


def measure(mono):
    windows = np.lib.stride_tricks.sliding_window_view(np.pad(mono, WINDOW // 2), WINDOW)[::HOP]
    taper = np.hanning(WINDOW)
    # Bound the temporary FFT working set, including when the game is recording.
    bins = 651
    mag = np.empty((len(windows), bins))
    for i in range(0, len(windows), 128):
        batch = np.fft.rfft(windows[i:i + 128] * taper)
        mag[i:i + 128] = np.abs(batch[:, :bins]) / (WINDOW / 4)

    def flux(gain):
        spectrum = np.log1p(gain * mag)
        # Positive spectral change, centered halfway between the compared windows.
        derivative = np.maximum(0, spectrum[LAG:] - spectrum[:-LAG]).sum(axis=1)
        result = smooth(np.pad(derivative, LAG // 2), 4)
        return result / result.max()

    # Compress the loudest bins to retain high-frequency transients.
    attack = .65 * flux(80) + .35 * flux(5)
    bass = smooth(np.sqrt((mag[:, 1:6] ** 2).sum(axis=1)), 13)
    return attack / attack.max(), bass / bass.max()


def landmarks(signal, regions):
    rows = []
    for tag, start, end in regions:
        lo = round(start * RATE / HOP)
        hi = round(end * RATE / HOP)
        i = lo + int(signal[lo:hi].argmax())
        sample = i * HOP
        frame = (sample * FPS + RATE // 2) // RATE
        rows.append(dict(id=tag, search=[start, end], sample=sample, seconds=sample / RATE,
                         frame=frame, frameSeconds=round(frame / FPS, 6),
                         errorMs=round((frame / FPS - sample / RATE) * 1000, 3),
                         relativePeak=round(float(signal[i]), 4)))
    return rows


def old_comparison(plan, markers):
    rows, first = [], 0
    for shot in json.loads(plan.read_text(encoding="utf8"))["timeline"]:
        if first:
            closest = min(markers, key=lambda m: abs(m["sample"] - first * RATE // FPS))
            rows.append(dict(camera=shot["camId"], oldFrame=first,
                             nearestAccent=closest["id"], accentFrame=closest["frame"],
                             oldMinusAccentFrames=first - closest["frame"]))
        first += shot["frames"]
    if first != END:
        raise ValueError("V3 comparison requires the original 1134-frame decision list")
    return rows


def build(wav, plan=None):
    attack, bass = measure(read_pcm(wav))
    cuts, other = landmarks(attack, REGIONS), landmarks(attack, SECONDARY)
    boundaries = [0, *(r["frame"] for r in cuts), END]
    lengths = [b - a for a, b in zip(boundaries, boundaries[1:])]
    if min(lengths) < 1 or any(abs(r["errorMs"]) > 500 / FPS for r in cuts):
        raise ValueError("Out-of-order cuts or excessive frame quantization")
    pre = landmarks(bass, (("lead_1", 29.23, 29.70), ("lead_2", 31.48, 31.95),
                           ("lead_3", 33.70, 34.15)))
    result = dict(pcmSha256=PCM, fps=FPS, frames=END, sampleRate=RATE, hopSamples=HOP,
                  resolutionMs=1000 * HOP / RATE, windowSamples=WINDOW,
                  convention="Zero-based inclusive in, exclusive out. Positive timing error is late.",
                  method="Centered spectral flux peaks in selected phrases of the supplied master",
                  boundaries=boundaries, lengths=lengths, cuts=cuts,
                  voiceFrames=boundaries[-4:-1], voiceBassLeadIns=pre,
                  secondary=other, fadeStart=END - 24)
    if plan is not None:
        result["v3Nearest"] = old_comparison(plan, cuts + other)
    return result


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("wav", nargs="?", type=Path, default=MASTER)
    p.add_argument("output", nargs="?", type=Path, default=MASTER.with_name("beats.json"))
    p.add_argument("--plan", type=Path, default=OLD_PLAN if OLD_PLAN.is_file() else None)
    args = p.parse_args()
    if args.output.suffix.lower() != ".json" or args.output.resolve() in {
            f.resolve() for f in [args.wav, args.plan] if f is not None}:
        p.error("Specify a separate JSON output")
    report = build(args.wav, args.plan)
    args.output.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf8")
    print("Boundaries", report["boundaries"])
    print("Shot lengths", report["lengths"])
    print("Voice accents", report["voiceFrames"])
    print("Maximum rounding error (ms)", max(abs(r["errorMs"]) for r in report["cuts"]))
