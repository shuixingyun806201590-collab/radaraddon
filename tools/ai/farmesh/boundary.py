"""The meshShaderDiag BOUNDARY line nearest a shot: python3 boundary.py <run dir>... [--shot fm_h150_level]
From latest.log: the time of "[FM] SHOT <shot>_<tag>.png" and the "FAR-MESH with the pack: BOUNDARY ..." line closest in time
(lines saying "too few" skipped); one row per run."""
import os, re, sys
from datetime import datetime
args = sys.argv[1:]; shot = 'fm_h150_level'
if '--shot' in args:
    i = args.index('--shot'); shot = args[i + 1]; args = args[:i] + args[i + 2:]
T = lambda l: datetime.strptime(re.match(r'\[(\d+\w+\d+ [\d:.]+)\]', l).group(1), '%d%b%Y %H:%M:%S.%f')
print('| run | shot at | BOUNDARY at (dt s) | target L S H | mesh L S H | dL dH (px) |')
print('|---|---|---|---|---|---|')
for d in args:
    tag = os.path.basename(d.rstrip('/')); log = open(os.path.join(d, 'latest.log'), errors='replace').read().splitlines()
    st = next((T(l) for l in log if '[FM] SHOT %s_%s.png' % (shot, tag) in l), None)
    bl = [(T(l), l) for l in log if 'BOUNDARY target' in l]
    if not st or not bl:
        print('| %s | %s | none |  |  |  |' % (tag, st)); continue
    t, l = min(bl, key=lambda x: abs((x[0] - st).total_seconds()))
    m = re.search(r'target (L [\d.]+ S [\d.]+ H \d+) \| mesh (L [\d.]+ S [\d.]+ H \d+) \| (dL [-+\d]+% dH \d+) \(([^)]*)\)', l)
    print('| %s | %s | %s (%+.1f) | %s | %s | %s (%s) |' % (tag, st.strftime('%H:%M:%S'), t.strftime('%H:%M:%S'), (t - st).total_seconds(), *(m.groups() if m else ('?',) * 4)))
