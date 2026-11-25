#!/usr/bin/env python3
"""Bench B: one frame of a stagemark CSV as a table: per stage (first/last listener) the draw FBO, depth state and,
for each sample point, main depth + colour (and DH depth). usage: stagemark_summary.py samples.csv [frame_index_from_end=2]"""
import csv, sys
rows = list(csv.DictReader(open(sys.argv[1])))
back = int(sys.argv[2]) if len(sys.argv) > 2 else 2
# frames: split at after_sky/first (the frame column was 0 in the first probe build)
frames, cur = [], []
for r in rows:
    if r['stage'].endswith('after_sky') and r['prio'] == 'first' and cur and cur[-1]['stage'] != r['stage']:
        frames.append(cur); cur = []
    cur.append(r)
frames.append(cur)
F = frames[-back] if len(frames) >= back else frames[-1]
pts = []
for r in F:
    if r['pt'] not in pts: pts.append(r['pt'])
print(f'# {len(frames)} frames in file; showing #{len(frames)-back}; points: ' + ' '.join(f"{p}=({r['x']},{r['y']})" for p in pts for r in [next(x for x in F if x['pt']==p)]))
key = lambda r: (r['stage'], r['prio'])
seen = []
for r in F:
    if key(r) not in seen: seen.append(key(r))
for k in seen:
    rs = [r for r in F if key(r) == k]
    r0 = rs[0]
    st = f"{k[0].replace('minecraft:',''):28s}{k[1]:5s} fb={r0['drawFb']} dt={r0['depthTest'][0]} dm={r0['depthMask'][0]} df={r0['depthFunc']} bl={r0['blend'][0]} dhTex={r0['dhDepthTex']}"
    if 'dhTexFormat' in r0: st += f" fmt={r0['dhTexFormat']} {r0.get('dhClip','')}"
    print(st)
    for r in rs:
        print(f"    {r['pt']:6s} main d={float(r['mainDepth']):.6f} rgb=({r['mainR']:>3},{r['mainG']:>3},{r['mainB']:>3})  dh d={r['dhDepth']}")
