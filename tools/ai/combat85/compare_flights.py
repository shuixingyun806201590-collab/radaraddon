"""Compare isolated flights in a shared battle window, including short runs.

python compare_flights.py PATH_TO_haihou-frame77 id1 id2 ...
Reads progress.txt and test/farmesh-flight-ID-frames.csv. No installed world access.
"""
import csv
import math
from argparse import ArgumentParser
from pathlib import Path
from statistics import fmean, median


def load(root, log, identifier):
    def before(moment, tag):
        return next(t for t, line in reversed(log) if t < moment and tag in line)

    battle = before(identifier, '84 BATTLE_BEGIN')
    start = before(battle, '84trace ')
    assert not any(start < t < identifier and '84 CONTROL_END' in line for t, line in log)
    with (root / 'test' / f'farmesh-flight-{identifier}-frames.csv').open(encoding='utf-8-sig') as stream:
        rows = [(float(d['t_ms']) + start - battle, d) for d in csv.DictReader(stream)]
    assert rows and 0 < rows[-1][0] < 300_000
    return rows


def report(rows, seconds):
    samples = [d for t, d in rows if 0 <= t < seconds * 1000 and not int(d['context_flags'])]
    frames = sorted(float(d['whole_ms']) for d in samples)
    duration = sum(frames) / 1000
    rate = len(frames) / duration
    low = 1000 / fmean(frames[-math.ceil(len(frames) / 100):])
    p99 = frames[math.ceil(len(frames) * .99) - 1]
    spikes = [d for d in samples if float(d['whole_ms']) > 100]
    gc = sum(float(d['gc_n']) > 0 for d in spikes)
    tps = sum(int(d['integrated_ticks']) for d in samples) / duration
    gap = max(int(d['integrated_end_gap_max_ns']) for d in samples) / 1e6
    speed = median(float(d['speed_est_mps']) for d in samples)
    return (f'{seconds:3d} {duration:6.2f} {rate:6.2f} {low:6.2f} {p99:6.1f} '
            f'{frames[-1]:6.1f} {len(spikes):4d} {gc:4d} {tps:6.2f} {gap:6.1f} {speed:6.1f}')


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path)
    parser.add_argument('ids', type=int, nargs='+')
    args = parser.parse_args()
    lines = (args.root / 'progress.txt').read_text(encoding='utf-8').splitlines()
    log = [(int(line[:13]), line) for line in lines if line[:13].isdigit()]
    runs = {i: load(args.root, log, i) for i in args.ids}
    print('id            win   span    fps    low    p99   peak >100   gc    TPS maxGap    m/s')
    durations = {i: min(80, int(rows[-1][0] // 1000)) for i, rows in runs.items()}
    for common in (True, False):
        print('common' if common else 'individual, up to 80s')
        for i, rows in runs.items():
            print(i, report(rows, min(durations.values()) if common else durations[i]))


if __name__ == '__main__':
    main()
