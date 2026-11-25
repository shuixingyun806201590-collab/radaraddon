"""Per-phase summary of a cc_abc.sh run. Usage: cc_abc_sum.py <out_dir>"""
import re, sys, os

d = sys.argv[1]
TS = re.compile(r'^\[(\d+)\w+(\d{4}) (\d+):(\d+):(\d+)\.(\d+)\]')


def t(line):
    m = TS.match(line)
    return int(m.group(3)) * 3600 + int(m.group(4)) * 60 + int(m.group(5)) + int(m.group(6)) / 1000 if m else None


lines = open(os.path.join(d, 'latest.log'), errors='replace').read().splitlines()
marks = [(t(l), l.split('MPHASE ')[1].split()[0] + ' ' + l.split('MPHASE ')[1].split()[1] if 'MPHASE' in l and 'start' in l else 'stop') for l in lines if '[CHAT] MPHASE' in l]
bounds = []
for i, (ts, name) in enumerate(marks):
    if name == 'stop': continue
    end = marks[i + 1][0] if i + 1 < len(marks) else 1e9
    bounds.append((name.split()[0], ts, end))
first_mark = bounds[0][1] if bounds else 1e9
bounds = [('before', 0, first_mark)] + bounds


def phase_of(ts):
    for n, a, b in bounds:
        if ts is not None and a <= ts < b: return n
    return 'after'


stats = {}
last_reads = {}
reads_seq = []
for l in lines:
    ts = t(l); ph = phase_of(ts); s = stats.setdefault(ph, {'cku': [], 'tick': [], 'tps': [], 'reads': [], 'way': [], 'gate': 0, 'hitch': 0, 'cc': 0})
    if "Can't keep up" in l:
        m = re.search(r'Running (\d+)ms', l); s['cku'].append(int(m.group(1)) if m else 0)
    m = re.search(r'Overall: Mean tick time: ([\d.]+) ms\. Mean TPS: ([\d.]+)', l)
    if m: s['tick'].append(float(m.group(1))); s['tps'].append(float(m.group(2)))
    m = re.search(r'(\d+) reads answered without waiting', l)
    if m: s['reads'].append(int(m.group(1))); reads_seq.append((ph, int(m.group(1))))
    m = re.search(r'chunks on their way left to vanilla (\d+)', l)
    if m: s['way'].append(int(m.group(1)))
    if 'RiderChunkGate' in l: s['gate'] += 1
    if 'HITCH' in l: s['hitch'] += 1
    if 'MonitorBlockEntity' in l or 'Expected CC' in l: s['cc'] += 1
pr = [int(x.split('loaded=')[1]) for x in open(os.path.join(d, 'probe.txt'))] if os.path.exists(os.path.join(d, 'probe.txt')) else []
boots = sum(1 for x in open(os.path.join(d, 'bench.log'))) if os.path.exists(os.path.join(d, 'bench.log')) else 0
boots = sum(1 for x in open(os.path.join(d, 'bench.log')) if ' boot ' in x) if boots else 0
print(f'== {os.path.basename(d)}; monitor reloads (probe 0->1) {sum(1 for a, b in zip(pr, pr[1:]) if a == 0 and b == 1)}; CC boots {boots}')
prev = 0
for n, a, b in bounds + [('after', 0, 0)]:
    s = stats.get(n)
    if not s: continue
    r = s['reads']; dr = (r[-1] - prev) if r else 0; prev = r[-1] if r else prev
    print(f"[{n}] Can't keep up {len(s['cku'])} (behind {sum(s['cku'])/1000:.1f} s total, most {max(s['cku'], default=0)/1000:.1f} s); "
          f"TPS min {min(s['tps'], default=float('nan')):.1f} mean {sum(s['tps'])/len(s['tps']) if s['tps'] else float('nan'):.1f}; "
          f"tick mean {sum(s['tick'])/len(s['tick']) if s['tick'] else float('nan'):.1f} max {max(s['tick'], default=float('nan')):.1f} ms ({len(s['tick'])} samples); "
          f"reads answered without waiting +{dr} (now {r[-1] if r else '-'}); on their way left to vanilla {s['way'][-1] if s['way'] else '-'}; "
          f"[RiderChunkGate] lines {s['gate']}; HITCH lines {s['hitch']}; CC exceptions {s['cc']}")
