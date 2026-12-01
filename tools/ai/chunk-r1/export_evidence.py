"""Export the frozen five-pair series. Does not launch a game or alter measured inputs."""
import argparse
import copy
import gzip
import hashlib
import json
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parent


def clean_settings(settings):
    settings = copy.deepcopy(settings)
    settings.pop('privateDesktop', None)
    if 'javaExe' in settings:
        settings['javaExe'] = '<production Java 21 executable; see javaSha256>'
    return settings


def median(runs, role, section, key):
    return statistics.median(r['result'][section][key] for r in runs if r['role'] == role)


def number(v):
    return '未恢复/无样本' if v is None else f'{v:.3f}'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('destination', type=Path)
    args = parser.parse_args()
    manifest = json.loads((ROOT / 'series.json').read_text(encoding='utf8'))
    assert len(manifest['runs']) == 10, 'Export the complete frozen series, not a selected subset'
    for filename, expected in manifest['files'].items():
        assert hashlib.sha256((ROOT / filename).read_bytes()).hexdigest() == expected, filename
    dest = args.destination.resolve()
    dest.mkdir(parents=True, exist_ok=True)
    public = copy.deepcopy(manifest)
    receipts = {}
    for i, row in enumerate(public['runs']):
        assert row['pair'] == i // 2 + 1 and row['role'] == ('base', 'candidate')[i % 2]
        run = Path(row['result']['run'])
        target = dest / 'runs' / run.name
        target.mkdir(parents=True, exist_ok=True)
        row['result']['run'] = 'runs/' + run.name
        row['result']['settings'] = clean_settings(row['result']['settings'])
        (target / 'settings.json').write_text(json.dumps(row['result']['settings'], ensure_ascii=False, indent=2) + '\n', encoding='utf8')
        for name in ('frames.csv', 'ticks.csv', 'chunk-client.csv', 'chunk-server.csv'):
            raw = (run / name).read_bytes()
            (target / (name + '.gz')).write_bytes(gzip.compress(raw, compresslevel=9, mtime=0))
            receipts[row['result']['run'] + '/' + name] = hashlib.sha256(raw).hexdigest()
        for name in ('session.txt', 'cloud-state.txt'):
            (target / name).write_bytes((run / name).read_bytes())
        # This JVM safepoint-only log has no command line, player name, chat, IP, or world data.
        raw = (run / 'game' / 'bench-safepoint.log').read_bytes()
        (target / 'bench-safepoint.log.gz').write_bytes(gzip.compress(raw, compresslevel=9, mtime=0))
        receipts[row['result']['run'] + '/bench-safepoint.log'] = hashlib.sha256(raw).hexdigest()
    (dest / 'series.json').write_text(json.dumps(public, ensure_ascii=False, indent=2) + '\n', encoding='utf8')
    (dest / 'raw-sha256.json').write_text(json.dumps(receipts, indent=2) + '\n', encoding='utf8')
    runs = public['runs']
    lines = [
        '# CHUNK-R1 冻结五对实机对照', '',
        '> 本目录为测量证据，不是部署批准。验收 1–8 的最终状态见任务卡。未替换正式整合包。', '',
        '## 可复核范围', '',
        '- A：179b4c7cc；B：b5815e93e。完整 jar、探针和测量脚本 SHA-256 在 `series.json`。',
        '- ABAB 串行五对，只有一个 Minecraft 进程；每轮只复制同一世界种子头，航线区域全新。',
        '- 同一 NOXES VS 飞机、Create 座椅、物理力驱动；下降/低空/爬升/高空各两段。20/210 m/s，约330/1100高度。未以反复传送模拟飞行。',
        '- 1600×900，设置13区块、远景256，云开启且设置一致；B飞行有效半径5/7，落地回13。不是“全程保持13圈原版实体地形”的证明。',
        '- 136个模组，Java21、10547MiB、原生产GC参数；spark自动采样关闭，未删除慢帧。正式计时无截图、无敌机、无第二玩家、无构建任务。',
        '- 同一段约60秒高空热身不计分。“全程”是8个飞行阶段，降落恢复另计。1% low = 1000 / 最慢ceil(N×1%)帧的平均毫秒；p99线性插值。',
        '- >33.3ms列为原始计数及超出33.3ms的毫秒和；>3ms安全点重叠列单列，仍计入所有成绩。',
        '- 13圈恢复按原版范围且轴距≤13；原版额外第14圈缓冲边缺口在JSON另列，不能把这组成绩解释为14圈已全到齐。',
        '- 全帧、服务端tick、客户端区块到达、半径状态均保留为gzip；不包含存档或整份游戏日志。每秒到达序列在 `series.json` 的 `lowArrivals.perSecond`。', '',
        '## 每轮帧时间', '',
        '|对|版本|区段|帧数|p50 ms|p99 ms|1% low FPS|>33.3 帧|超出 ms|>50 帧|最大 ms|与>3ms安全点重叠慢帧|',
        '|---|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|',
    ]
    for row in runs:
        for section, label in (('overall', '8段'), ('low', '低空2段')):
            s = row['result'][section]
            lines.append('|{}|{}|{}|{}|{}|{}|{}|{}|{}|{}|{}|{}|'.format(row['pair'], row['role'], label, s['n'], number(s['p50Ms']), number(s['p99Ms']), number(s['fps1pctLow']), s['slow33'], number(s['excess33Ms']), s['over50'], number(s['maxMs']), s['slow33OverlappingSafepointGt3']))
    lines += ['', '## 服务端、加载与落地', '',
              '|对|版本|TPS 全/低|平均MSPT 全/低|p99 MSPT 全/低|低空到达 块/s 第1/2段|前3缺块均值|前3缺块总和/样本|恢复13秒|相邻>50ms帧对|触地前3×3缺块|',
              '|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|']
    for row in runs:
        r = row['result']; s = r['server']; low = r['lowServer']; landing = r['landing']
        lines.append('|{}|{}|{}/{}|{}/{}|{}/{}|{}|{}|{}/{}|{}|{}|{}|'.format(
            row['pair'], row['role'], number(s['tps']), number(low['tps']), number(s['msptMean']), number(low['msptMean']), number(s['msptP99']), number(low['msptP99']),
            '/'.join(number(a['meanPerSecond']) for a in r['lowArrivals']), number(r['frontMissingMean']), r['frontMissingSum'], r['frontSamples'], number(landing['restored13Seconds']), landing['consecutiveGt50Pairs'], landing['beforeTouchdownMissing3']))
    lines += ['', '## 五轮中位数与逐对方向', '', '|低空指标|A 中位数|B 中位数|变化|B较好对数|', '|---|---:|---:|---:|---:|']
    for key, title, larger in [('fps1pctLow','1% low FPS',True),('p99Ms','p99 ms',False),('slow33','>33.3ms帧数',False),('excess33Ms','超出33.3ms总和',False)]:
        a = median(runs, 'base', 'low', key); b = median(runs, 'candidate', 'low', key)
        better = sum((runs[i+1]['result']['low'][key] > runs[i]['result']['low'][key]) if larger else (runs[i+1]['result']['low'][key] < runs[i]['result']['low'][key]) for i in range(0,10,2))
        change = '基线为0' if a == 0 else f'{(b/a-1)*100:+.2f}%'
        lines.append(f'|{title}|{number(a)}|{number(b)}|{change}|{better}/5|')
    low_pass = sum(r['result']['low']['fps1pctLow'] >= 30 for r in runs if r['role']=='candidate')
    slow_totals = {role:sum(r['result']['low']['slow33'] for r in runs if r['role']==role) for role in ('base','candidate')}
    excess_totals = {role:sum(r['result']['low']['excess33Ms'] for r in runs if r['role']==role) for role in ('base','candidate')}
    restore_pass = sum(runs[i+1]['result']['landing']['restored13Seconds'] is not None and runs[i]['result']['landing']['restored13Seconds'] is not None and runs[i+1]['result']['landing']['restored13Seconds'] <= runs[i]['result']['landing']['restored13Seconds'] for i in range(0,10,2))
    front_pass = sum(runs[i+1]['result']['frontMissingMean'] < runs[i]['result']['frontMissingMean'] for i in range(0,10,2))
    lines += ['', f'- B低空1% low≥30：{low_pass}/5；不是“从不出现低于30的瞬时帧”的保证。',
              f'- 五轮合计：低空>33.3ms帧数{slow_totals["base"]}→{slow_totals["candidate"]}，超出毫秒和{number(excess_totals["base"])}→{number(excess_totals["candidate"])}ms。中位数改善不能掩盖偶发长停顿。',
              f'- B落地恢复时间≤同对A：{restore_pass}/5。恢复不更慢的要求必须单独判定，不能用低帧改善抵消。',
              f'- B低空前3缺块均值低于同对A：{front_pass}/5；原始总和和样本数同时保留。',
              '- 只有五对，逐对波动与中位数均公开，不把改善百分比当作统计显著性证明。',
              '- “帧簇”在本批固定定义为恢复窗口内连续两帧都>50ms；所有单帧和原始时间戳同时保留，可复核更宽时间窗口。', '',
              '## 重算', '',
              '将每个run目录的四份CSV解压；将bench-safepoint.log解压到该run的game/bench-safepoint.log。使用同批 `tools/ai/chunk-r1/analyze.py` 读取，即可从原始数据重算。公开settings去掉机器路径和私有桌面名称，其他条件和hash不变。', '']
    (dest / 'README.md').write_text('\n'.join(lines), encoding='utf8')
    print(f'Exported {len(runs)} runs to {dest}; low>=30 {low_pass}/5, restore<=base {restore_pass}/5, front lower {front_pass}/5')


if __name__ == '__main__':
    main()
