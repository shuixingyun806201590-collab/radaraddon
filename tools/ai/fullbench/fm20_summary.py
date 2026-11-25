"""FM2-0 per-case summary from radaraddon-selfcheck-*-frames.csv (stationary / llvmpipe / ~1 fps class).
Usage: python3 fm20_summary.py <case_dir> [<case_dir> ...]"""
import csv, glob, os, sys, statistics as st


def q(s, p):
    i = max(0, min(len(s) - 1, int(-(-p * len(s) // 1)) - 1)); return s[i]


def low(s, share):
    k = max(1, round(len(s) * share)); return 1000 / (sum(s[-k:]) / k)


def period(t, x, thr):
    """local spikes of series x (> thr and > 2x local median); interval stats; autocorrelation peak 0.2-3 s on a 50 ms grid."""
    n = len(x); spk = []
    for i in range(n):
        lo, hi = max(0, i - 15), min(n, i + 16)
        if x[i] > thr and x[i] > 2 * st.median(x[lo:hi]): spk.append(t[i])
    iv = [(b - a) / 1000 for a, b in zip(spk, spk[1:])]
    near1 = sum(1 for v in iv if .9 <= v < 1.1)
    g = []; j = 0; tt = t[0]
    while tt < t[-1]:
        while j + 1 < n and t[j + 1] <= tt: j += 1
        g.append(x[j]); tt += 50
    m = st.mean(g); var = sum((v - m) ** 2 for v in g) or 1
    best = max(((L * 0.05, sum((g[i] - m) * (g[i + L] - m) for i in range(len(g) - L)) / var) for L in range(4, min(61, len(g) - 1))), key=lambda z: z[1], default=(0, 0))
    return len(spk), (st.median(iv) if iv else None), (near1 / len(iv) if iv else None), best


for d in sys.argv[1:]:
    fs = sorted(glob.glob(os.path.join(d, 'radaraddon-selfcheck-*-frames.csv')))
    if not fs: print(f'== {d}: no frames.csv'); continue
    rows = list(csv.DictReader(open(fs[-1])))
    cols = list(rows[0].keys()); parts = [c for c in cols[5:] if c.endswith('_ms') and c not in ('gc_ms', 'server_tick_ms')]
    t = [float(r['t_ms']) for r in rows]; w = [float(r['whole_ms']) for r in rows]; s = sorted(w)
    run = longest = 0.0
    for v in w:
        run = run + v if v > 33 else 0; longest = max(longest, run)
    print(f'== {os.path.basename(d.rstrip("/"))}: {fs[-1].split("/")[-1]}')
    print(f'frames {len(w)} over {(sum(w))/1000:.1f} s; median {q(s,.5):.1f} P95 {q(s,.95):.1f} P99 {q(s,.99):.1f} P99.9 {q(s,.999):.1f} max {s[-1]:.1f} ms; '
          f'1% low {low(s,.01):.2f} fps, 0.1% low {low(s,.001):.2f} fps; >33 {sum(v>33 for v in w)} >50 {sum(v>50 for v in w)} >100 {sum(v>100 for v in w)}; longest run >33 ms {longest/1000:.1f} s')
    tot = [sum(float(r[p] or 0) for p in parts) for r in rows]
    print('this mod per frame (mean / P99 / max ms): ' + '; '.join(f'{p[:-3]} {st.mean(float(r[p] or 0) for r in rows):.2f}/{q(sorted(float(r[p] or 0) for r in rows),.99):.2f}/{max(float(r[p] or 0) for r in rows):.2f}' for p in parts))
    ts = sorted(tot); print(f'this mod sum: mean {st.mean(tot):.2f} median {q(ts,.5):.2f} P99 {q(ts,.99):.2f} max {ts[-1]:.2f} ms; share of frame time {sum(tot)/sum(w)*100:.2f}%')
    gcn = sum(int(r['gc_n'] or 0) for r in rows); gcms = sum(int(r['gc_ms'] or 0) for r in rows)
    sv = [float(r['server_tick_ms']) for r in rows if r['server_tick_ms']]
    print(f'GC in frames: {gcn} collections, {gcms} ms; server tick ms median {st.median(sv) if sv else float("nan"):.1f} max {max(sv) if sv else float("nan"):.1f}; mesh on in {sum(r["mesh"]=="1" for r in rows)}/{len(rows)} frames')
    for name, series, thr in (('whole frame', w, 50.0), ('this mod sum', tot, 5.0)):
        k, med, share1, best = period(t, series, thr)
        print(f'periodicity [{name}] local spikes {k}; interval median {med if med is None else round(med,2)} s; share of intervals in 0.9-1.1 s {share1 if share1 is None else round(share1,2)}; autocorr peak 0.2-3 s at {best[0]:.2f} s r={best[1]:.3f}')
