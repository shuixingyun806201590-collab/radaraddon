"""python compare.py before-frames.csv [after-frames.csv ...]. No full-width CSV retained."""
import csv
import math
from pathlib import Path
import statistics
import sys

GAUGES = ("backlog", "colour_pending", "ready_parts", "truth_pending",
          "request_keys_pending", "build_dirty_tiers", "building_tiers", "resident_tiles")
TOTALS = ("requests_held_total", "build_held_total")


def analyse(path):
    steady, allocations, heap, gauges, counters = [], [], [], {}, {}
    seconds = active = gc = pauses = flags0 = over = with_pause = gaps = late = map_bytes = 0
    end = {}
    steady_heap = 0
    gc_valid = True
    with path.open(encoding="utf-8-sig", newline="") as src:
        for r in csv.DictReader(src):
            t = float(r["t_ms"])/1000
            ms = float(r["whole_ms"])
            heap.append(int(r["heap_used_mb"]))
            seconds += ms / 1000
            gc_valid &= int(r["gc_cycle_n"]) >= 0 and int(r["gc_pause_ms"]) >= 0
            gc += int(r["gc_cycle_n"])
            pauses += int(r["gc_pause_ms"])
            gaps += ms >= 1000
            late += ms >= 1000 and t >= 368
            if int(r["context_flags"]) == 0:
                active += ms / 1000
                flags0 += 1
                if int(r["map_tick_alloc_bytes"]) >= 0:
                    map_bytes += int(r["map_tick_alloc_bytes"])
                if ms > 100:
                    over += 1
                    with_pause += int(r["gc_pause_n"]) > 0
                if ms < 100:
                    steady.append(ms)
                    steady_heap += heap[-1]
                    if int(r["render_alloc_bytes"]) >= 0:
                        allocations.append(int(r["render_alloc_bytes"]))
            for key in GAUGES:
                if key in r:
                    end[key] = int(r[key])
                    gauges[key] = max(gauges.get(key,0), end[key])
            for key in TOTALS:
                val = int(r[key])
                prev, total, resets = counters.get(key, (val,0,0))
                counters[key] = (val, total + max(0,val-prev), resets + (val < prev))
    if not steady or not allocations or seconds<=0 or not active:
        raise ValueError(f"{path}: insufficient valid data")
    steady.sort()
    print(path.name)
    print(f"frames={len(heap)} s={seconds:.3f} unflagged={flags0} steady={len(steady)}"
          f" >=1s={gaps} >=1s_from_368s={late} unflagged>100ms={over} with_pause={with_pause}"
          f" >100ms_per_active_min={over*60/active:.2f}")
    print(f"frame_weighted_heap_MiB_mean/peak={statistics.mean(heap):.2f}/{max(heap)}"
          f" steady_heap_MiB={steady_heap/len(steady):.2f}")
    print(f"cycles={gc} cycles/s={gc/seconds:.3f} pause_ms={pauses}" if gc_valid else "GC split unavailable")
    print(f"steady_ms_mean/p95={statistics.mean(steady):.3f}/{steady[math.ceil(.95*len(steady))-1]:.3f}"
          f" render_B/frame={statistics.mean(allocations):.2f} unflagged_map_B={map_bytes}"
          f" map_B/active_s={map_bytes/active:.0f}")
    for key,(val,total,resets) in counters.items():
        print(f"{key} end={val} positive_deltas/s={total/seconds:.3f} resets={resets}")
    print("peak/end", *(f"{key}={peak}/{end[key]}" for key,peak in gauges.items()))


if __name__ == "__main__":
    if len(sys.argv)<2:
        raise SystemExit(__doc__)
    for name in sys.argv[1:]:
        analyse(Path(name))
