"""Verify the offline Minecraft OggAudioStream -> OpenAL Soft loopback recording."""
from pathlib import Path
import json
import sys
import numpy as np


def db_rms(signal):
    return 10 * np.log10(np.maximum(np.mean(signal ** 2, axis=-1), 1e-12))


def measure(path):
    raw = np.fromfile(path.with_suffix(".s16"), "<i2").reshape(-1, 2) / 32768
    pcm = np.memmap(path, dtype="<f4", mode="r").reshape(-1, 2)
    wraps = [int(n) for n in path.with_suffix(".wraps").read_text().split()]
    assert len(wraps) == 4 and np.ptp(np.diff([0] + wraps)) <= 2
    assert np.isfinite(pcm).all() and np.max(np.abs(pcm)) < 1
    # A full 10 ms silence also covers at least one complete aligned 5 ms bin.
    windows = db_rms(pcm[:len(pcm)//240*240].reshape(-1, 480))
    silence = int((windows < -60).sum())
    steps = np.abs(raw[0] - raw[-1])
    normal = np.percentile(np.abs(np.diff(raw, axis=0)), 99.9, axis=0)
    # Compare both sides of each actual AL_SAMPLE_OFFSET rollover.
    endpoints = np.array([pcm[n-4800:n+4800].reshape(2, -1) for n in wraps])
    jump = float(np.abs(np.diff(db_rms(endpoints), axis=1)).max())
    peak = db_rms(raw[:len(raw)//3200*3200].reshape(-1, 6400))
    return dict(frames=len(raw), wraps=wraps, quiet_5ms_bins=silence,
                min_5ms_dbfs=round(float(windows.min()), 2),
                max_join_100ms_db=round(jump, 3),
                seam_step_over_p999=round(float((steps/normal).max()), 3),
                peak_100ms_dbfs=round(float(peak.max()), 2),
                median_100ms_dbfs=round(float(np.median(peak)), 2))


if __name__ == "__main__":
    root = Path(sys.argv[1])
    report = {p.stem: measure(p) for p in sorted(root.glob("*_loop.f32"))}
    assert set(report) == {"rain_light_loop", "rain_moderate_loop", "rain_heavy_loop",
                           "rain_muffled_loop", "sad_wind_loop"}
    (root / "levels.json").write_text(json.dumps(report, indent=2) + "\n")
    for name, values in report.items():
        print(name, values)
        assert values["quiet_5ms_bins"] == 0
        assert values["max_join_100ms_db"] < 3
        assert values["seam_step_over_p999"] <= 1
        if name in {"rain_muffled_loop", "sad_wind_loop"}:
            assert values["peak_100ms_dbfs"] - values["median_100ms_dbfs"] < 10
