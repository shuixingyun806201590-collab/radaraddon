"""Summarize repeated pairs, e.g. python compare.py run1/mesh run1/surface run2/mesh run2/surface."""
import csv
import hashlib
import statistics
import sys
from collections import defaultdict
from pathlib import Path


def rows(path):
    with path.open() as f:
        yield from csv.DictReader(f)


def percentile(values, p):
    return sorted(values)[int(len(values)*p)] / 1e6


def summary(values):
    return [len(values), *(round(percentile(values, p), 4) for p in (.5, .95, .99)),
            round(max(values) / 1e6, 4)]


if len(sys.argv) < 3 or not len(sys.argv) % 2:
    raise SystemExit(__doc__)
samples = defaultdict(list)
paired = defaultdict(list)
strips = defaultdict(list)
hashes = set()
for i, (rt, col) in enumerate(zip(map(Path, sys.argv[1::2]), map(Path, sys.argv[2::2]))):
    for folder in (rt, col):
        if "PASS" not in (folder/"trial.log").read_text(errors="replace").splitlines():
            raise ValueError(f"Missing PASS in {folder}")
    hashes.add(hashlib.sha256((col/"rgb.bin").read_bytes()).hexdigest())
    for q in rows(rt/"resident.csv"):
        samples["resident GPU", q["x"], q["z"], q["method"]].append(int(q["gpu_ns"]))
    for q in rows(rt/"loads.csv"):
        x, z = int(q["x"]), int(q["z"])
        samples[q["method"]].append(int(q["ns"]))
        if int(q["mask"]) == 65535:
            paired[q["method"], i, x, z].append(int(q["ns"]))
    grid = {}
    for q in rows(col/"surface.csv"):
        x, z = int(q["x"]), int(q["z"])
        grid[x, z] = q
        for name in ["full_ns", "hit_ns", "mesh_ns", "load_ns", "draw_ns"]:
            samples[name].append(int(q[name]))
            if ("ram32", i, x, z) in paired:
                paired[name, i, x, z].append(int(q[name]))
    for x, z in grid:
        if all((x, z+j) in grid for j in range(9)):
            for name in ["full_ns", "hit_ns"]:
                strips[name].append(sum(int(grid[x, z+j][name]) for j in range(9)))
if len(hashes) != 1:
    raise ValueError("Surface captures differ")
print("RGB", hashes.pop())
print("n / median / p95 / p99 / max (ms)")
for name, v in samples.items():
    print(name, summary(v))
for name, v in strips.items():
    print("9-page sum", name, summary(v))
matched = defaultdict(dict)
for (method, i, x, z), v in paired.items():
    if ("full_ns", i, x, z) in paired:
        matched[method][i, x, z] = statistics.median(v)
for name, group in matched.items():
    print("complete", name, summary(group.values()))
for a, b in [("ram32", "full_ns"), ("live32", "full_ns"), ("ram32", "packedHit")]:
    speeds = [value/matched[b][pos] for pos, value in matched[a].items()]
    if speeds:
        print("paired", a, b, "median ratio", round(statistics.median(speeds), 3),
              "wins", sum(r > 1 for r in speeds), "/", len(speeds))
