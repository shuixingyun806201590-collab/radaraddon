"""Read one or more farmesh-flight captures. Example:
python compare.py old-frames.csv new-frames.csv --heap-mib 10240 12288

Use the heap limits reported by the corresponding recordings, never an observed peak.
Compare matched routes/settings only. Whole-frame and nested allocation scopes overlap.
1% low follows DhGroundFrameTrace.low (all, round) or FlightTraceContext.Summary
(unflagged, ceil). Both tail sizes and rates are shown for historical comparisons.
0.1% low always rounds and is supplemental for the unflagged section.
"""
import argparse
from array import array
import csv
import math
from pathlib import Path
from statistics import fmean


GAUGES = """heap_used_mb request_keys_pending build_dirty_tiers building_tiers resident_tiles
            backlog colour_pending ready_parts truth_pending""".split()
COUNTERS = ["requests_held_total", "build_held_total"]
WORK = """present_completed generated_completed rack_spawn_accepted direct_missile_spawn_accepted
          guidance_batches chunk_packet_calls""".split()
ALLOC = """render_alloc_bytes client_tick_alloc_bytes chunk_decode_alloc_bytes
           map_tick_alloc_bytes cbc_tick_alloc_bytes""".split()
STAGES = """poll_ms solid_ms transl_ms level_ms render_stage_ms parts_uploaded_ms
            composite_ground_pass_ms composite_water_pass_ms chunk_packet_ns
            dh_client_tick_ns server_tick_ms integrated_tick_max_ns integrated_end_gap_max_ns""".split()
GC = ["gc_cycle_n", "gc_cycle_ms", "gc_pause_n", "gc_pause_ms"]


def read_frames(path):
    required = ["whole_ms", "context_flags", "alloc_sampled", "mesh"] + GC + GAUGES + COUNTERS + ALLOC + WORK
    with path.open(encoding="utf-8-sig", newline="") as f:
        rows = csv.reader(f)
        header = next(rows, [])
        missing = set(required).difference(header)
        if missing or len(header) != len(set(header)):
            raise ValueError(f"{path}: duplicate headers or missing columns {sorted(missing)}")
        data = {k: array("d") for k in required + STAGES if k in header}
        selected = [(header.index(k), k, col) for k, col in data.items()]
        for line, row in enumerate(rows, 2):
            if len(row) != len(header):
                raise ValueError(f"{path}:{line}: incomplete frame")
            for pos, key, col in selected:
                try:
                    v = float(row[pos]) if row[pos] or key not in STAGES else -1
                    if not math.isfinite(v) or (key == "whole_ms" and v <= 0):
                        raise ValueError
                except ValueError:
                    raise ValueError(f"{path}:{line}: invalid {key}") from None
                col.append(v)
        if not data["whole_ms"]:
            raise ValueError(f"{path}: no frames")
        return data


def percentile(ordered, percent):
    return ordered[(len(ordered) * percent + 99) // 100 - 1]


def tail_count(size, permille, *, ceil=False):
    # Positive Java Math.round uses half-up, unlike Python's round at ties.
    return max(1, (size * permille + (999 if ceil else 500)) // 1000)


def low_fps(ordered, permille, *, ceil=False):
    n = tail_count(len(ordered), permille, ceil=ceil)
    return 1000 / fmean(ordered[-n:])


def overlap(counts, indices):
    valid = [counts[i] for i in indices if counts[i] >= 0]
    if not valid:
        return "n/a"
    hits = sum(v > 0 for v in valid)
    return f"{hits}/{len(valid)} ({hits / len(valid):.1%})"


def report(data, indices, heap_mib, *, unflagged):
    if not indices:
        print("No frames")
        return

    def values(key):
        col = data[key]
        return [col[i] for i in indices if col[i] >= 0]

    whole = data["whole_ms"]
    frames = sorted(values("whole_ms"))
    seconds = math.fsum(frames) / 1000
    stalls = [i for i in indices if whole[i] > 100]
    others = [i for i in indices if whole[i] <= 100]
    rounded = low_fps(frames, 10)
    ceiling = low_fps(frames, 10, ceil=True)
    print(f"frames={len(frames)} seconds={seconds:.3f} fps={len(frames)/seconds:.2f} "
          f"1%low={ceiling if unflagged else rounded:.2f} 0.1%low={low_fps(frames, 1):.2f}")
    print(f"1%low_rule={'ceil' if unflagged else 'round'} "
          f"round={rounded:.2f} (k={tail_count(len(frames), 10)}) "
          f"ceil={ceiling:.2f} (k={tail_count(len(frames), 10, ceil=True)}) "
          f"0.1%low_rule=round (k={tail_count(len(frames), 1)})")
    print(f"whole_ms mean={fmean(frames):.3f} p95={percentile(frames, 95):.3f} "
          f"p99={percentile(frames, 99):.3f} max={frames[-1]:.3f} "
          f">33={sum(t > 33 for t in frames)} >50={sum(t > 50 for t in frames)} "
          f">100={len(stalls)} ({len(stalls)*60/seconds:.2f}/min)")
    # FlightTraceGc records per-interval deltas. Concurrent cycle time is not pause time.
    for key in ("gc_cycle", "gc_pause"):
        counts = data[key + "_n"]
        valid = [i for i in indices if counts[i] >= 0]
        count = sum(counts[i] for i in valid)
        minutes = math.fsum(whole[i] for i in valid) / 60000
        rate = f"{count:.0f} ({count/minutes:.2f}/min)" if valid else "n/a"
        times = values(key + "_ms")
        elapsed = f"{sum(times):.0f}" if times else "n/a"
        print(f"{key} n={rate} ms={elapsed} ({len(times)} frames) "
              f"overlap >100ms={overlap(counts, stalls)} <=100ms={overlap(counts, others)}")

    print(f"mesh_on_frames={sum(values('mesh')):.0f}", " ".join(f"{k}={sum(values(k)):.0f}" for k in WORK))
    sampled = sum(v > 0 for v in values("alloc_sampled"))
    packets = [i for i in indices if data["chunk_packet_calls"][i] > 0]
    missing = sum(data["alloc_sampled"][i] <= 0 for i in packets)
    print(f"alloc_sampled={sampled} (chunk/map/CBC only) packet_frames={len(packets)} "
          f"packet_frames_without_meter={missing}")
    if packets and not missing:
        print(f"chunk handler B/call={sum(values('chunk_decode_alloc_bytes'))/sum(values('chunk_packet_calls')):.1f}")
    print("metric                         frames         mean          p95          p99          max      total_B")
    for key in GAUGES + ALLOC + STAGES:
        if key not in data:
            continue
        scale = 1e6 if key.endswith("_ns") else 1
        seq = sorted(v / scale for v in values(key))
        if not seq or (key in ALLOC[2:] and not sampled):
            print(f"{key:30}    n/a")
            continue
        # Nested allocation counters include zero-call intervals, as in the CSV.
        total = f"{sum(seq):13.0f}" if key in ALLOC else ""
        print(f"{key.replace('_ns', '_ms'):30} {len(seq):6} {fmean(seq):12.3f} "
              f"{percentile(seq, 95):12.3f} {percentile(seq, 99):12.3f} {seq[-1]:12.3f}{total}")
        if key == "heap_used_mb" and heap_mib:
            print(f"  heap limit={heap_mib} MiB mean={fmean(seq)/heap_mib:.2%} "
                  f"peak={seq[-1]/heap_mib:.2%} frames >=95%={sum(v >= heap_mib*.95 for v in seq)/len(seq):.2%}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("files", type=Path, nargs="+")
    parser.add_argument("--heap-mib", type=int, nargs="+", help="one verified limit per file, in order")
    args = parser.parse_args()
    if args.heap_mib and (len(args.heap_mib) != len(args.files) or min(args.heap_mib) <= 0):
        parser.error("provide one positive --heap-mib value per file")
    for path, limit in zip(args.files, args.heap_mib or [None] * len(args.files)):
        data = read_frames(path)
        plain = [i for i, flags in enumerate(data["context_flags"]) if flags == 0]
        print(f"\n{path}  marked={len(data['whole_ms']) - len(plain)}")
        # Compare only adjacent samples in the original stream, never across filtered gaps.
        for key in COUNTERS:
            a = data[key]
            delta = sum(max(0, a[i] - a[i-1]) for i in range(1, len(a)))
            resets = sum(a[i] < a[i-1] for i in range(1, len(a)))
            print(f"{key} start={a[0]:.0f} end={a[-1]:.0f} observed increments={delta:.0f} resets={resets}")
        print("[all]")
        report(data, range(len(data["whole_ms"])), limit, unflagged=False)
        print("[context_flags == 0]")
        report(data, plain, limit, unflagged=True)


if __name__ == "__main__":
    main()
