"""FM2-0 frames.csv: spike interval histogram and autocorrelation of frame time (periodic ~1 s spike check).
Usage: python3 fm20_period.py <frames.csv> [spike_ms=50]
A spike = a frame whose whole_ms is > spike_ms AND > 2x the median of the 31 frames around it (local spike)."""
import csv, sys, statistics as st

path = sys.argv[1]; thr = float(sys.argv[2]) if len(sys.argv) > 2 else 50.0
rows = list(csv.DictReader(open(path)))
t = [float(r['t_ms']) for r in rows]; w = [float(r['whole_ms']) for r in rows]
n = len(w)
print(f'frames {n}, span {(t[-1]-t[0])/1000:.1f} s, median {st.median(w):.1f} ms')
spk = []
for i in range(n):
    lo, hi = max(0, i - 15), min(n, i + 16)
    med = st.median(w[lo:hi])
    if w[i] > thr and w[i] > 2 * med: spk.append(t[i])
print(f'local spikes (> {thr} ms and > 2x local median): {len(spk)}')
iv = [(b - a) / 1000 for a, b in zip(spk, spk[1:])]
if iv:
    bins = [0, .25, .5, .75, .9, 1.1, 1.5, 2, 3, 5, 10, 1e9]
    h = [0] * (len(bins) - 1)
    for x in iv:
        for k in range(len(bins) - 1):
            if bins[k] <= x < bins[k + 1]: h[k] += 1; break
    print('spike interval histogram (s): ' + ', '.join(f'[{bins[k]:g},{bins[k+1]:g}) {h[k]}' for k in range(len(h)) if h[k]))
    print(f'intervals median {st.median(iv):.2f} s; share within 0.9-1.1 s: {sum(1 for x in iv if .9 <= x < 1.1)/len(iv):.2f}')
# autocorrelation of frame time resampled on a 50 ms grid (each grid cell = the time of the frame covering it)
step = 50.0; g = []; j = 0; tt = t[0]
while tt < t[-1]:
    while j + 1 < n and t[j + 1] <= tt: j += 1
    g.append(w[j]); tt += step
m = st.mean(g); v = sum((x - m) ** 2 for x in g) or 1
def ac(lag): return sum((g[i] - m) * (g[i + lag] - m) for i in range(len(g) - lag)) / v
lags = range(4, 61)  # 0.2 .. 3.0 s
acs = [(l * step / 1000, ac(l)) for l in lags]
best = max(acs, key=lambda x: x[1])
print('autocorr (50 ms grid) at 0.5/1.0/1.5/2.0 s: ' + ', '.join(f'{L:.1f}s {a:.3f}' for L, a in acs if abs(L * 2 - round(L * 2)) < 1e-9 and L in (0.5, 1.0, 1.5, 2.0)))
print(f'autocorr peak in 0.2-3 s: lag {best[0]:.2f} s, r={best[1]:.3f}')
