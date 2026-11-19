#!/usr/bin/env python3
"""SOLDIER-4B3: the card's 4.10 table from two batch dirs (run_batch.sh: run<i>.test.log / run<i>.events.log).

python3 tools/ai/soldier/beh_batch.py <before dir> <after dir>
Void runs (no aim on either side) are listed and left out; a run with no side wiped out by its end is censored (wipe time None).
"""
import pathlib
import statistics
import sys

sys.path.insert(0, str(pathlib.Path(__file__).parent))
from beh_stats import metrics4b3  # noqa: E402


def load(d):
    runs, void = [], []
    for t in sorted(pathlib.Path(d).glob('run*.test.log'), key=lambda p: int(p.name[3:].split('.')[0])):
        m = metrics4b3(str(t), str(t).replace('.test.log', '.events.log'))
        if not m or not m['valid']:
            void.append(t.name)
            continue
        runs.append(m)
    return runs, void


def col(runs, k):
    return [r[k] for r in runs if r.get(k) is not None]


def fmt(v, pct=False):
    if v is None:
        return '-'
    return f'{100 * v:.1f}%' if pct else f'{v:.1f}'


def main():
    sets = {name: load(d) for name, d in (('before', sys.argv[1]), ('after', sys.argv[2]))}
    for name, (runs, void) in sets.items():
        print(f'{name}: {len(runs)} valid runs, void {len(void)} {void}')
    rows = [('same-shooter cooldown loss (mean of runs)', 'same_shooter_loss', True), ('other-shooter cooldown loss', 'other_shooter_loss', True),
            ('enemy soldier-seconds in the open (mean)', 'enemy_open_s', False), ('fighting under cover share', 'cover_share', True), ('fighting beside cover (1.5) share', 'cover_near_share', True),
            ('closest pair a second, median of runs', 'pair_median', False), ('each to its nearest mate, median of runs', 'own_median', False), ('dealt by the campaign (E)', 'dealt_E', False),
            ('dealt by the player\'s (F)', 'dealt_F', False), ('goal ns mean', 'cost_mean_ns', False), ('goal ns max', 'cost_max_ns', False),
            ('cover cells / s', 'cover_cells_per_s', False)]
    for label, k, pct in rows:
        vals = {n: col(r, k) for n, (r, _) in sets.items()}
        print(f'{label:44s} ' + '  '.join(f'{n} {fmt(statistics.mean(v) if v else None, pct)}' for n, v in vals.items()))
    for n, (runs, _) in sets.items():
        w = [r['wipe_s'] for r in runs]
        print(f'wipe time from the first aim {n}: ' + ', '.join('censored' if x is None else str(x) for x in w))
        print(f'exchange (dealt E / F) {n}: ' + ', '.join(f"{r['dealt_E']:.0f}/{r['dealt_F']:.0f}" for r in runs))


if __name__ == '__main__':
    main()
