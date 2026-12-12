"""Compare user-selected intervals. No automatic scene matching or FPS acceptance."""
import argparse
import csv
import math
from statistics import mean

def window(path, start, duration):
    with open(path, encoding="utf-8-sig", newline="") as stream:
        rows = [r for r in csv.DictReader(stream) if start <= float(r["t_ms"]) < start + duration]
    valid = [r for r in rows if r["flip_calls"] == r["poll_calls"] == "1"
             and r.get("gap_2s", "0") == "0" and 0 < float(r["whole_ms"]) < 2000]
    if not valid:
        raise ValueError(f"{path}: no single flip/poll frames in window")
    ms = sorted((float(r["whole_ms"]) for r in valid), reverse=True)
    hz = 1000 / mean(ms)
    print(path, f"{start} ms, {len(ms)}/{len(rows)} valid, {hz:.2f} Hz",
          f"low1={1000 / mean(ms[:max(1, math.floor(len(ms)*.01+.5))]):.2f}" if len(ms) >= 100 else "low1=n/a (<100 frames)")
    for key in ("render_alloc_bytes", "client_tick_ns", "item_draw_ns", "item_draws"):
        values = [float(r[key]) for r in valid if r.get(key) and float(r[key]) >= 0]
        if values:
            print(f"  mean {key}={mean(values):.2f} ({len(values)} frames)")
    for key in ("combat_client_fx_calls", "client_chunk_loads", "integrated_ship_spills_blocked", "integrated_ship_stacks_consumed",
                "client_item_joins", "gear_terrain_off"):
        if key in rows[0]:
            print(f"  total {key}={sum(int(r[key]) for r in rows)} (all intervals)")
    return hz

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline")
    parser.add_argument("start_ms", type=float)
    parser.add_argument("duration_ms", type=float)
    parser.add_argument("--compare", nargs=2, metavar=("CSV", "START_MS"))
    args = parser.parse_args()
    before = window(args.baseline, args.start_ms, args.duration_ms)
    if args.compare:
        after = window(args.compare[0], float(args.compare[1]), args.duration_ms)
        print(f"Observed ratio {after / before:.3f}x. Check matching scene, settings, event counts and coverage.")
