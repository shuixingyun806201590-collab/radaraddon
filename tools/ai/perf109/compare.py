"""Compare two farmesh-flight -frames.csv recordings. Uses only the standard library."""
import argparse
from array import array
import csv
import math
from pathlib import Path
from statistics import fmean
import sys

REQUIRED = """whole_ms render_alloc_bytes rings_ms track_render_ns quad_stream_ns
context_flags track_hulls_seen speed_est_mps""".split()
ADDITIONAL = """asks_ms parts_uploaded_ms colours_put_in_ms composite_ground_pass_ms
composite_water_pass_ms cloud_active mesh dynamic_upload_ns named_upload_ns
quad_stream_calls quad_stream_bytes map_tick_alloc_bytes client_tick_alloc_bytes
trail_us sprite_interpolations_skipped heap_used_mb gc_cycle_n gc_cycle_ms
gc_pause_ms generated_completed flight_steps""".split()


def read_frames(path):
    with path.open('r', encoding='utf-8-sig', newline='') as f:
        reader = csv.reader(f)
        header = next(reader, [])
        missing = set(REQUIRED).difference(header)
        if missing:
            raise ValueError(f'{path}: 缺少列 {sorted(missing)}')
        columns = {k: array('d') for k in REQUIRED + ADDITIONAL if k in header}
        selected = [(header.index(k), k, data) for k, data in columns.items()]
        for line, row in enumerate(reader, 2):
            if len(row) != len(header):
                raise ValueError(f'{path}:{line}: 帧记录不完整')
            for index, key, data in selected:
                try:
                    value = float(row[index])
                    if not math.isfinite(value) or (key == 'whole_ms' and value <= 0):
                        raise ValueError
                except ValueError:
                    raise ValueError(f'{path}:{line}: {key} 数值无效') from None
                data.append(value)
        if not columns['whole_ms']:
            raise ValueError(f'{path}: 无采样帧')
        return columns


def percentile(ordered, percent):
    return ordered[(len(ordered) * percent + 99) // 100 - 1]


def low_fps(ordered, permille):
    n = max(1, (len(ordered) * permille + 500) // 1000)
    return 1000 / fmean(ordered[-n:])


def summary(c, indices=None):
    indices = range(len(c['whole_ms'])) if indices is None else indices
    result = {'采样帧数': len(indices)}
    if not indices:
        return result

    def values(key):
        a = c[key]
        return [a[i] for i in indices]

    frames = sorted(values('whole_ms'))
    duration = math.fsum(frames) / 1000
    result.update({
        '帧时间合计 (s)': duration,
        'whole_ms 均值 (ms)': fmean(frames),
        'whole_ms P95 (ms)': percentile(frames, 95),
        'whole_ms P99 (ms)': percentile(frames, 99),
        'whole_ms 最大 (ms)': frames[-1],
        '1% low (FPS)': low_fps(frames, 10),
        '0.1% low (FPS)': low_fps(frames, 1),
        'render_alloc_bytes 均值 (B)': fmean(values('render_alloc_bytes')),
        'render_alloc_bytes 均值 (MB)': fmean(values('render_alloc_bytes')) / 1e6,
        'rings_ms 最大 (ms)': max(values('rings_ms')),
    })
    for k in ('track_render_ns', 'quad_stream_ns'):
        timings = sorted(values(k))
        result[k + ' 均值 (ms)'] = fmean(timings) / 1e6
        result[k + ' P99 (ms)'] = percentile(timings, 99) / 1e6
        result[k + ' 最大 (ms)'] = timings[-1] / 1e6
    stalls = sum(t > 100 for t in frames)
    result['>100 ms 帧数'] = stalls
    result['>100 ms 帧数 / 分钟'] = stalls * 60 / duration
    result['≥1000 ms 帧数'] = sum(t >= 1000 for t in frames)
    return result


def extras(c):
    duration = math.fsum(c['whole_ms']) / 1000
    result = {}
    for k in ('asks_ms', 'parts_uploaded_ms', 'colours_put_in_ms',
              'composite_ground_pass_ms', 'composite_water_pass_ms',
              'dynamic_upload_ns', 'named_upload_ns'):
        if k in c:
            result[k + ' 最大 (ms)'] = max(c[k]) / (1e6 if k.endswith('_ns') else 1)
    stages = ('asks_ms', 'parts_uploaded_ms', 'colours_put_in_ms', 'composite_ground_pass_ms')
    if all(k in c for k in stages):
        result['远景四阶段合计 >1.5 ms 帧数'] = sum(
            math.fsum(row) > 1.5 for row in zip(*(c[k] for k in stages)))
    for key, unit, scale in (
            ('quad_stream_calls', '次', 1), ('quad_stream_bytes', 'MB', 1e6),
            ('sprite_interpolations_skipped', '次', 1), ('trail_us', 'μs', 1),
            ('client_tick_alloc_bytes', 'MB', 1e6), ('heap_used_mb', 'MiB', 1)):
        if key in c:
            result[f'{key} 均值 ({unit})'] = fmean(c[key]) / scale
    if 'map_tick_alloc_bytes' in c:
        result['map_tick_alloc_bytes 合计 (MB)'] = math.fsum(c['map_tick_alloc_bytes']) / 1e6
    # FlightTraceGc emits -1 when the JVM has no split cycle/pause beans.
    # Preserve missing data rather than reporting negative or zero-duration GC.
    if 'gc_cycle_n' in c:
        result['GC cycle / s'] = (math.fsum(c['gc_cycle_n']) / duration
                                  if min(c['gc_cycle_n']) >= 0 else None)
    for k in ('gc_cycle_ms', 'gc_pause_ms'):
        if k in c:
            result[k + ' 合计 (ms)'] = int(sum(c[k])) if min(c[k]) >= 0 else None
    return result


def sections(c):
    clean = [i for i, flags in enumerate(c['context_flags']) if flags == 0]
    tracks = [i for i, n in enumerate(c['track_hulls_seen']) if 2 <= n <= 3]
    speed = c['speed_est_mps']
    coverage = {
        'speed_est_mps 最大 (m/s)': max(speed),
        '速度 ≥50 m/s 帧数': sum(v >= 50 for v in speed),
        'track_hulls_seen 均值': fmean(c['track_hulls_seen']),
        'track_hulls_seen 最大': int(max(c['track_hulls_seen'])),
        '同屏 2–3 辆帧数': len(tracks),
        'context_flags 非零帧数': len(speed) - len(clean),
    }
    for k in ('mesh', 'cloud_active', 'flight_steps', 'generated_completed'):
        if k in c:
            coverage[k + ' >0 帧数'] = sum(x > 0 for x in c[k])
    return {
        '全量帧': summary(c),
        '场景覆盖': coverage,
        '远景、上传与分配': extras(c),
        'context_flags = 0（保留长帧）': summary(c, clean),
        '同屏 2–3 辆（保留长帧）': summary(c, tracks),
        '同屏 2–3 辆且 context_flags = 0': summary(c, [i for i in tracks if c['context_flags'][i] == 0]),
    }


def fmt(v):
    if v is None:
        return '无数据'
    return str(v) if isinstance(v, int) else f'{v:.3f}'


def report(before, after=None):
    first = sections(read_frames(before))
    second = sections(read_frames(after)) if after else {}
    out = ['# FarMesh 飞行与地面采样', '', f'基线文件为 {before.name}。',
           f'复测文件为 {after.name}。' if after else '复测待测，尚无第二份 CSV。', '',
           '帧时间采用 whole_ms，P95 / P99 取最近秩。低帧率按最慢 1% / 0.1% 帧平均耗时的倒数计算，'
           '帧数四舍五入且至少取 1 帧。MB 按 10⁶ B 计。', '',
           '全量保留所有长帧和界面帧。分组按各自 CSV 筛选，时长和负载不同会影响结果。'
           'GC 周期累计耗时可重叠，不代表主线程停顿时长。', '']
    for title, values in first.items():
        compare = second.get(title, {})
        out += [f'## {title}', '', '| 指标 | 基线 | 复测 | 变化率 |', '|---|---:|---:|---:|']
        for label in dict.fromkeys([*values, *compare]):
            a, b = values.get(label), compare.get(label)
            delta = f'{(b / a - 1) * 100:+.2f}%' if a and b is not None else '—'
            out.append(f'| {label} | {fmt(a)} | {fmt(b) if after else "待测"} | {delta} |')
        out.append('')
    return '\n'.join(out)


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('before', type=Path)
    p.add_argument('after', type=Path, nargs='?')
    p.add_argument('--out', type=Path, help='Write UTF-8 Markdown instead of stdout')
    opts = p.parse_args()
    try:
        body = report(opts.before, opts.after)
        if opts.out:
            if opts.out.resolve() in {x.resolve() for x in (opts.before, opts.after) if x}:
                p.error('输出文件不能覆盖采样 CSV')
            opts.out.write_text(body, encoding='utf-8')
        else:
            sys.stdout.buffer.write(body.encode('utf-8'))
    except (ValueError, OSError) as e:
        p.error(str(e))
