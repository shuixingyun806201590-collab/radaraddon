#!/usr/bin/env python3
"""Stage timing runs (FmTest -Dfm.scplan=stage): one row each: the load at the start (run.sh), tiles worked out, wall and
thread CPU ms a tile, the five stages' CPU ms, the biome asks a tile (samples, quarters) and the biome stage's us an ask.
Usage: stagesum.py <run dir>...   (the run's .out beside the dir holds the load line)"""
import os, re, sys

print('| run | load at start | tiles | wall ms | CPU ms | heights | kinds | biomes | snow | rest | asks samples | asks quarters | us an ask |')
print('|---|---|---|---|---|---|---|---|---|---|---|---|---|')
for d in sys.argv[1:]:
    d = d.rstrip('/')
    txt = open(os.path.join(d, 'out.txt'), errors='replace').read()
    load = '-'
    if os.path.exists(d + '.out'):
        m = re.search(r'load at start: (\S+ \S+ \S+)', open(d + '.out').read())
        if m: load = m.group(1)
    srv = re.findall(r'SERVER .*', txt)
    s = srv[-1] if srv else ''
    t = re.search(r'tiles worked out (\d+) \(([\d.]+) ms each(?:, ([\d.]+) ms of its thread\'s CPU)?', s)
    st = re.search(r'heights ([\d.]+) kinds ([\d.]+) biomes ([\d.]+) snow ([\d.]+) rest ([\d.]+)', s)
    a = re.search(r'biome asks a tile (\d+) at samples, (\d+) at quarters', s)
    us = '-'
    if st and a and int(a.group(1)) + int(a.group(2)) > 0:
        us = '%.1f' % (1000 * float(st.group(3)) / (int(a.group(1)) + int(a.group(2))))
    print('| %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s |' % (
        os.path.basename(d), load, t.group(1) if t else '-', t.group(2) if t else '-', (t.group(3) or '-') if t else '-',
        ' | '.join(st.groups()) if st else '- | - | - | - | -', a.group(1) if a else '-', a.group(2) if a else '-', us))
