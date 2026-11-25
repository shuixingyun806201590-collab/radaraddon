"""台架 C ①：把 dhprobe 行与 DH 库环统计汇成 Markdown。用法：python dhprobe_table.py <c1 结果目录> [地点 ...]"""
import csv, os, re, sys

root = sys.argv[1]
sites = sys.argv[2:] or ['mountain', 'coast', 'building']
states = [('fresh', '刚生成'), ('settled', '生成完')]


def parse(line):
    m = re.search(r'every (\d+) blocks:(.*)', line)
    s = int(m.group(1))
    out = {'spacing': s}
    for part in m.group(2).split(' | ')[1:]:
        g = re.match(r'(\d+) cols (cold|warm): ([\d.]+) ms \(([\d.]+) a col\), found (\d+)(.*)', part.strip())
        if not g:
            continue
        n, cw = int(g.group(1)), g.group(2)
        out[f'{n}{cw}_ms'] = float(g.group(3)); out[f'{n}_found'] = int(g.group(5))
        rest = g.group(6)
        c = re.search(r'against (\d+) loaded: top off median (\S+) p95 (\S+) most (\S+), bed off median (\S+) p95 (\S+), water same (\d+)%, top block same (\d+)%', rest)
        if c:
            out[f'{n}_cmp'] = c.groups()
    return out


print('### 耗时与找到数（每格两次：首次 / 立即重复；冷 = 新软缓存，热 = 同缓存再读）\n')
print('| 地点 | 状态 | 间距 | 16 冷/热 ms | 64 冷/热 ms | 256 冷/热 ms | 找到 16/64/256 |')
print('|---|---|---|---|---|---|---|')
cmp_rows, ring_rows = [], []
for site in sites:
    for st, stn in states:
        d = os.path.join(root, f'{site}-{st}')
        p = os.path.join(d, 'dhprobe-lines.txt')
        if not os.path.exists(p):
            continue
        runs = [parse(l) for l in open(p) if 'radaraddon-dh-probe' in l]
        for s in (8, 512):
            rr = [r for r in runs if r['spacing'] == s]
            if not rr:
                continue
            cell = lambda n: ' ; '.join(f"{r.get(f'{n}cold_ms', '?')}/{r.get(f'{n}warm_ms', '?')}" for r in rr)
            found = ' ; '.join(f"{r.get('16_found')}/{r.get('64_found')}/{r.get('256_found')}" for r in rr)
            print(f'| {site} | {stn} | {s} | {cell(16)} | {cell(64)} | {cell(256)} | {found} |')
            if s == 8 and '256_cmp' in rr[0]:
                cmp_rows.append((site, stn, rr[0]['256_cmp']))
        rp = os.path.join(d, 'rings-before.csv')
        if os.path.exists(rp):
            rows = [r for r in csv.reader(l for l in open(rp) if not l.startswith('#'))]
            ring_rows.append((site, stn, rows[1:]))
print('\n### dhprobe 8 的 256 列对已加载真实区块（首次运行）\n')
print('| 地点 | 状态 | 顶面差 中位/p95/最大 | 海床差 中位/p95 | 水面一致 | 顶方块一致 |')
print('|---|---|---|---|---|---|')
for site, stn, c in cmp_rows:
    n, t50, t95, tmax, b50, b95, w, b = c
    print(f'| {site} | {stn} | {t50}/{t95}/{tmax} | {b50}/{b95} | {w}% | {b}% |')
print('\n### 找到率随距离（DH SQLite，probe 前快照；每档 256 格；"可读" = L0 有数据 = 公开 API 能读）\n')
if ring_rows:
    hdr = [f'{r[0]}–{r[1]}' for r in ring_rows[0][2]]
    print('| 地点 | 状态 | ' + ' | '.join(hdr) + ' |')
    print('|---|---|' + '---|' * len(hdr))
    for site, stn, rows in ring_rows:
        print(f'| {site} | {stn} 已生成% | ' + ' | '.join(r[3] for r in rows) + ' |')
        print(f'| {site} | {stn} 可读% | ' + ' | '.join(r[4] for r in rows) + ' |')
        print(f'| {site} | {stn} 仅粗档% | ' + ' | '.join(r[6] for r in rows) + ' |')
