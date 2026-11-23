"""One line per VSPEED-3 bench run: python3 summarize.py /root/bench/results/<tag>...
Entering = ticks of the fly phase with the player's chunk >= 68 (the base's chunks 80..120 come into a view of 10 from 70 on) plus
the first 8 s of the hold. TPS / MSPT from the per-second lines of the same span (fly + first 3 s of hold) and of the quiet hold
(hold s 10..25) for reference."""
import re, sys, os
for d in sys.argv[1:]:
    L = open(os.path.join(d, 'vs3.log')).read().splitlines()
    cfg = next((l for l in L if l.startswith('CONFIG')), '?')
    spread = re.search(r'spreadChunkSends (\w+)', cfg).group(1)
    T = [l.split() for l in L if l.startswith('T ')]
    ent = [t for t in T if int(t[3]) == 2 or int(t[7]) >= 68]
    sends = [int(t[9]) for t in ent]
    big = sorted(sends, reverse=True)[:5]
    over6 = sum(1 for s in sends if s > 6)
    S = [l for l in L if l.startswith('S ')]
    def val(l, k):
        return float(re.search(r'\b' + k + r' (-?[\d.]+)', l).group(1))
    fly = [l for l in S if val(l, 'ph') == 1]
    hold = [l for l in S if val(l, 'ph') == 2]
    span = fly + hold[:3]
    quiet = hold[10:]
    def stats(ls):
        if not ls: return 'n/a'
        return 'tps %.1f (min %d) mspt avg %.0f max %.0f' % (sum(val(l, 'tps') for l in ls) / len(ls), min(val(l, 'tps') for l in ls),
            sum(val(l, 'mspt_avg') for l in ls) / len(ls), max(val(l, 'mspt_max') for l in ls))
    holes = [re.search(r'lacks (\d+) of (\d+)', l).groups() for l in L if l.startswith('HOLES')]
    mix = next((l for l in L if l.startswith('MIXIN')), '')
    print('%s spread=%s | entering: max/tick %d top5 %s ticks>6 %d of %d, chunks %d | fly+3s: %s | quiet hold: %s | holes %s | mixin %s' % (
        os.path.basename(d), spread, max(sends or [0]), big, over6, len(sends), sum(sends), stats(span), stats(quiet),
        ' '.join('%s/%s' % h for h in holes), 'spreadSends' in mix))
