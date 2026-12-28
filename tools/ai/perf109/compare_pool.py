"""Compare three TK-017 N54 runs. Preserve every interval including shots and view changes."""
from pathlib import Path
import argparse
import csv
import json
import os
from statistics import median
from compare import extras, read_frames, summary


def recording(root):
    receipt = json.loads((root / 'receipt.json').read_text(encoding='utf8'))
    if not receipt['ok']:
        raise ValueError(f'{root}: failed pool receipt')
    source, = root.glob('farmesh-flight-*-frames.csv')
    c = read_frames(source)
    if len(c['whole_ms']) != 105 or next((i for i, v in enumerate(c['speed_est_mps']) if v > 0), -1) != 47:
        raise ValueError(f'{root}: expected 105 intervals and camera move at interval 48')
    with source.open(encoding='utf-8-sig', newline='') as fp:
        rows = list(csv.DictReader(fp))
    ticks = sum(int(r['client_ticks']) for r in rows)
    m = summary(c)
    m.update(extras(c))
    m['客户端 tick 总数'] = ticks
    m['每 tick 客户端分配 (KB)'] = sum(c['client_tick_alloc_bytes']) / max(1, ticks) / 1000
    m['三车同屏帧数'] = sum(v == 3 for v in c['track_hulls_seen'])
    if 'gc_n' in rows[0] and 'gc_ms' in rows[0]:
        peak = max(range(47), key=c['track_render_ns'].__getitem__)
        m['近景履带峰值所在区间'] = peak + 1
        m['该区间内 GC 时间 (ms，不能直接从履带耗时扣除)'] = int(rows[peak]['gc_ms'])
        no_gc = [i for i in range(47) if int(rows[i]['gc_n']) == 0]
        m['近景无 GC 计数变化的区间数'] = len(no_gc)
        m['该子集履带峰值 (ms，仅辅助诊断)'] = max(
            (c['track_render_ns'][i] / 1e6 for i in no_gc), default=None)
    for key, indices in [('近景', range(47)), ('转场', range(47, 65)), ('远景', range(65, 105))]:
        part = summary(c, indices)
        for label in ('track_render_ns 均值 (ms)', 'track_render_ns P99 (ms)', 'render_alloc_bytes 均值 (MB)'):
            m[f'{key} {label}'] = part[label]
    return source, receipt, c, m


def table(sets):
    out = ['| 指标 | 旧版 | 上一轮 | 本轮 |', '|---|---:|---:|---:|']
    for k in sets[0]:
        row = [values.get(k) for values in sets]
        if all(v is None for v in row):
            continue
        out.append('| ' + k + ' | ' + ' | '.join(
            '无数据' if v is None else f'{v:.3f}' if isinstance(v, float) else str(v)
            for v in row) + ' |')
    return out


def split(c, path):
    with path.open(encoding='utf8', newline='') as fp:
        raw = [{k: int(v) for k, v in r.items()} for r in csv.DictReader(fp)]
    # CSV wraps flush() from the outside, counters time its inside. Check alignment
    # using those two independent clocks, without choosing high or low result frames.
    if len(raw) < 105 or any(a['pos'] != j for j, a in enumerate(raw)):
        raise ValueError('incomplete END snapshots')
    def agreement(i):
        errors = [abs((a['queueNs'] + a['flushNs']) / 1e3 - t * 1e3)
                  for a, t in zip(raw[i:], c['colours_put_in_ms'])]
        return sum(x <= 10 for x in errors), -median(errors)
    offset = max(range(len(raw) - 104), key=agreement)
    frames = raw[offset:offset+105]
    score, center = agreement(offset)
    if score < 100 or center < -2:
        raise ValueError(f'cannot align counters reliably: {score}/105, median {-center:.2f} us')
    if any(r['layoutNs'] + r['drawNs'] > t + 1000
           for r, t in zip(frames, c['track_render_ns'])):
        raise ValueError('track timing and END snapshots are out of phase')
    def total(k):
        return sum(row[k] for row in frames)
    out = ['## 本轮分段计量', '',
           f'以颜色队列与 flush 之和反查 CSV 时序，首行索引 {offset}，误差不超过 10 μs 的有 {score}/105 个区间，中位绝对误差 {-center:.3f} μs。计时为渲染线程墙钟，包含驱动等待和调度。', '',
           f"- 每帧获准写缓存的车辆峰值 {max(r['admitted'] for r in frames)}。相机投影等发生变化时回到逐帧计算。",
           f"- 共用骨骼模板新建 {total('meshBuilds')} 次，环带求解请求 {total('solves')} 次，额外的精确路径 {total('exactSolves')} 次，"
           f"环线命中 {total('layoutHits')} / {total('layoutHits') + total('layouts')}。"
           f"复用变换后的链节 {total('leafHits')} 次，更新缓存 {total('leafUpdates')} 次，处理链节 {total('links')} 个。",
           f"- 颜色上传 {total('calls')} 次，{total('bytes'):,} B。单次提交最大 {max(r['maxBytes'] for r in frames):,} B。", '']
    if max(r['admitted'] for r in frames) > 1 or max(r['maxBytes'] for r in frames) > 15552:
        raise ValueError('cache admission or upload byte bound violated')
    out += ['| 机位 | 渲染排数 | 远景排数 | 模板新建 | 排布命中 | 缓存更新板数 | 回放板数 | 逐板绘制总耗时 ms |',
            '|---|---:|---:|---:|---:|---:|---:|---:|']
    for name, rows in [('近景', frames[:47]), ('转场', frames[47:65]), ('远景', frames[65:])]:
        vals = [str(sum(row[k] for row in rows)) for k in
                ['rows', 'farRows', 'meshBuilds', 'layoutHits', 'leafUpdates', 'leafHits']]
        ms = sum(row['drawNs'] for row in rows) / 1e6
        out.append(f"| {name} | " + ' | '.join(vals) + f" | {ms:.3f} |")
    out += ['', '### 最慢的五个履带区间', '',
            '| 区间 | 履带 ms | 环带排布 ms | 逐板绘制 ms | 其余 ms | 模板新建数 | 更新板数 | 回放板数 |',
            '|---:|---:|---:|---:|---:|---:|---:|---:|']
    for i in sorted(range(105), key=c['track_render_ns'].__getitem__, reverse=True)[:5]:
        a = frames[i]
        t = c['track_render_ns'][i]
        other = t-a['layoutNs']-a['drawNs']
        out.append(f"| {i+1} | {t/1e6:.3f} | {a['layoutNs']/1e6:.3f} | {a['drawNs']/1e6:.3f} | {other/1e6:.3f} | {a['meshBuilds']} | {a['leafUpdates']} | {a['leafHits']} |")
    out += ['', '### 颜色链路', '',
            '每行单位为 ms。创建与填充包含于任务处理，绑定与上传包含于 flush，不可重复相加。纹理列为该区间最慢的一次 NativeImage.upload。', '',
            '| 区间 | 合计 | 任务 | 创建 | CPU 填色 | flush | 绑定 | 上传合计 | 最大单次 | 纹理 |',
            '|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|']
    indices = sorted(range(105), key=c['colours_put_in_ms'].__getitem__, reverse=True)[:5]
    biggest = max(range(105), key=lambda i: frames[i]['maxNs'])
    if biggest not in indices:
        indices.append(biggest)
    for i in indices:
        a = frames[i]
        ms = ' | '.join(f'{a[k]/1e6:.4f}' for k in ['queueNs','createNs','fillNs','flushNs','bindNs','uploadNs','maxNs'])
        kind = ['地面','水面'][a['plane']] if a['plane'] in (0,1) else ''
        tex = f"T{a['tier']} {kind} {a['w']}×{a['h']}" if kind else '无提交'
        if a['createNs']:
            plane = '地面' if a['createPlane'] == 0 else '水面'
            tex += f"（创建 T{a['createTier']} {plane}）"
        out.append(f"| {i+1} | {c['colours_put_in_ms'][i]:.3f} | {ms} | {tex} |")
    return out


def generate(roots, dest):
    datasets = [recording(p) for p in roots]
    def rel(path):
        return Path(os.path.relpath(path, dest.parent)).as_posix()
    lines = ['# TK-017 三车性能对照', '',
             'Forge 47.3.32，VS2，llvmpipe 2 线程，960×540。三辆 N54，24.5 m 和 48.5 m 固定机位。每组 105 个世界渲染区间，保留最初数帧、截图和转场。各轮其他进程、场景 tick 数与地形调度有差异。', '',
             '每组 1% 和 0.1% low 都仅取最慢一个区间。P95、P99 用最近秩。47 帧近景 P99 即最慢帧，全样本 P99 为第二慢帧。低帧率下每个区间可能包含多次客户端 tick。MB 取 10⁶ 字节。第 1–47 个区间为近景，第 48–65 个区间转场和等待，最后 40 个区间为远景。', '']
    lines += table([x[-1] for x in datasets])
    lines += [''] + split(datasets[-1][2], roots[-1]/'counters.csv') + ['', '## 截图及数据', '']
    for name,(file,receipt,_,_) in zip(['旧版','上一轮','本轮'], datasets):
        lines += [f"### {name} · {receipt['jar_sha256'][:12]}", '',
                  f"[CSV]({rel(file)}) · [回执]({rel(file.parent/'receipt.json')})", '']
        for view in ('near','far'):
            lines += [f"![{view}]({rel(file.parent/'screenshots'/(view+'.png'))})", '']
    if dest.resolve().suffix.lower() != '.md':
        raise ValueError('expected an output .md file')
    dest.write_text('\n'.join(lines), encoding='utf8')


if __name__ == '__main__':
    p = argparse.ArgumentParser()
    p.add_argument('roots', nargs=3, type=Path, help='three pool receipt folders in chronological order')
    p.add_argument('--out', required=True, type=Path)
    args = p.parse_args()
    generate(args.roots, args.out)
