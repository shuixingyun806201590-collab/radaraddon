"""Summarize measured CHUNK-R1 transitions. No simulation of the new threshold."""
import csv
import gzip
import hashlib
import io
import json
from pathlib import Path
from statistics import mean, median

EVIDENCE = Path(__file__).resolve().parents[3] / "docs/ai/evidence/chunk-r1-20261201"
hashes = json.loads((EVIDENCE / "raw-sha256.json").read_bytes())


def rows(directory, name):
    path = directory / name
    blob = gzip.decompress(path.with_suffix(".csv.gz").read_bytes())
    if hashlib.sha256(blob).hexdigest() != hashes[path.relative_to(EVIDENCE).as_posix()]:
        raise ValueError(f"Unverified input {path}")
    return list(csv.DictReader(io.StringIO(blob.decode("utf-8-sig"))))


def tick_ms(row):
    return (int(row["endNano"]) - int(row["startNano"])) / 1e6


def summary(samples):
    times = [tick_ms(r) for r in samples]
    return dict(n=len(times), meanMs=round(mean(times), 3), over50=sum(ms > 50 for ms in times))


def inspect():
    before, after, accel, fps, speed, off = [], [], [], [[], []], [], []
    improved, changed, by_run = 0, [0, 0], {}
    for path in sorted((EVIDENCE / "runs").iterdir()):
        if not path.is_dir():
            continue
        ticks = rows(path, "ticks.csv")
        frames = rows(path, "frames.csv")
        phases = []
        for k in ("1", "2"):
            i, = [j for j in range(1, len(ticks)) if ticks[j]["phase"] == "up"+k
                  and ticks[j-1]["tooFast"] == "0" and ticks[j]["tooFast"] == "1"]
            leave, = [j for j in range(1, len(ticks)) if ticks[j]["phase"] == "down"+k
                      and ticks[j-1]["tooFast"] == "1" and ticks[j]["tooFast"] == "0"]
            speed.append(float(ticks[i]["actualMps"]))
            off.append(float(ticks[leave]["actualMps"]))
            accel.extend(r for r in ticks if r["phase"] == "up"+k and 50 <= float(r["actualMps"]) < 70)
            left, right = ticks[i-20:i], ticks[i:i+20]
            if not all(r["phase"] == "up"+k and r["tooFast"] == str(int(j >= 20))
                       for j, r in enumerate(left+right)):
                raise ValueError("Window crosses an unrelated transition")
            before.extend(left)
            after.extend(right)
            improved += mean(map(tick_ms, left)) > mean(map(tick_ms, right))
            for side, (start, end) in enumerate([(i-20, i), (i, i+20)]):
                changed[side] += int(ticks[end-1]["newChunks"]) - int(ticks[start-1]["newChunks"])
                lo, hi = (int(ticks[m]["startNano"]) for m in (start, end))
                fps[side].extend(float(r["frameMs"]) for r in frames
                                 if lo <= int(r["nano"]) - float(r["frameMs"])*1e6
                                 and int(r["nano"]) < hi and float(r["frameMs"]) > 0)
            phases.append([speed[-1], summary(left), summary(right)])
        by_run[path.name] = phases
    if len(speed) != 20 or len(before) != 400 or len(after) != 400:
        raise ValueError("Missing runs")
    return dict(entrySpeed=[min(speed), median(speed), max(speed)], exitMedian=median(off),
                before=summary(before), after=summary(after), fasterWindows=improved, newChunks=changed,
                speed50to70=summary(accel), protected50to70=sum(int(r["tooFast"]) for r in accel),
                frames=[dict(n=len(g), meanMs=round(mean(g), 3), over50=sum(v > 50 for v in g)) for g in fps],
                runs=by_run)


if __name__ == "__main__":
    print(json.dumps(inspect(), indent=2))
