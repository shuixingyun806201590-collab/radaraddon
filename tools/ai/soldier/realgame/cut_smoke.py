"""SOLDIER-4B1: three clips from one harness run (SCENE=smoke), Chinese captions placed by the logs.

python3 cut_smoke.py <soldier-run.mp4> <rec.txt> <soldier-test.log> <run.out> <out-dir>
  4b1-1-smoke-bound.mp4  K1: the thrower's "smoke!", the round, the cloud, the bound to the wall behind it
  4b1-2-player-smoke.mp4 K2: the player's smoke bursts half way - the soldiers lose him, go to look where he was
  4b1-3-fall-back.mp4    K3: 4 of 6 killed -> "fall back!", smoke toward the player, the run back, the hold (30 s, shortened:
                         the clip jumps from the start of the hold to its end), back to the fight
1280x720, 30 fps; each clip 10-30 s, at most 5 MB. Event times: the driver's log (wall ms) and the game log (wall clock, UTC).
"""
import datetime
import os
import re
import subprocess
import sys

FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'


def esc(t):
    return t.replace(':', '\\:').replace("'", '')


def clip(mp4, dst, parts, title, events, env):
    """parts: [(a, b)] seconds in the recording, joined; events: [(t, text)] in recording seconds."""
    vf_title = f"drawbox=x=0:y=0:w=1280:h=40:color=black@0.55:t=fill,drawtext=fontfile={FONT}:text='{esc(title)}':x=10:y=10:fontsize=21:fontcolor=white"
    tmp = []
    for i, (a, b) in enumerate(parts):
        vf = [vf_title]
        busy = [-1.0, -1.0, -1.0]
        for t, text in sorted(events):
            if not (a - 0.5 <= t <= b):
                continue
            s, e = max(0.0, t - a), min(b - a, t - a + 6)
            row = next((r for r in range(3) if busy[r] <= s), min(range(3), key=lambda r: busy[r]))
            busy[row] = e
            y = 672 - row * 44
            vf.append(f"drawbox=x=0:y={y}:w=1280:h=42:color=black@0.55:t=fill:enable='between(t,{s:.1f},{e:.1f})',"
                      f"drawtext=fontfile={FONT}:text='{esc(text)}':x=12:y={y + 10}:fontsize=22:fontcolor=white:enable='between(t,{s:.1f},{e:.1f})'")
        out = f"{dst}.part{i}.mp4"
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-ss', f'{a:.2f}', '-i', mp4, '-t', f'{b - a:.1f}', '-vf', ','.join(vf), '-r', '30',
                        '-c:v', 'libx264', '-preset', 'slow', '-crf', '28', '-pix_fmt', 'yuv420p', '-an', out], check=True, env=env)
        tmp.append(out)
    if len(tmp) == 1:
        os.replace(tmp[0], dst)
    else:
        lst = dst + '.txt'
        with open(lst, 'w') as f:
            for p in tmp:
                f.write(f"file '{os.path.abspath(p)}'\n")
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', lst, '-c', 'copy', '-movflags', '+faststart', dst], check=True, env=env)
        for p in tmp + [lst]:
            os.remove(p)
    print(f'{dst}: {sum(b - a for a, b in parts):.1f}s, {os.path.getsize(dst) / 1e6:.2f} MB')


def main():
    mp4, rec, log, out, odir = sys.argv[1:6]
    r0 = int(open(rec).read().split()[1])
    mark = {}
    for line in open(log, encoding='utf-8'):
        ms, _, text = line.partition(' ')
        t = (int(ms) - r0) / 1000.0
        for key in ('K1 ', 'K2 PLAYER', 'K2 the player', 'K3 FALL', 'K3 the player', 'DONE'):
            if text.startswith(key) and key not in mark:
                mark[key] = t
    day = datetime.datetime.fromtimestamp(r0 / 1000, datetime.timezone.utc).date()
    ev = []   # (t, kind, text)
    for line in open(out, encoding='utf-8', errors='replace'):
        m = re.match(r'\[(\d\d):(\d\d):(\d\d)\].*\[Soldier\] (.*)', line)
        if not m:
            continue
        wall = datetime.datetime.combine(day, datetime.time(int(m.group(1)), int(m.group(2)), int(m.group(3))), datetime.timezone.utc).timestamp()
        ev.append((wall - r0 / 1000.0 + 0.5, m.group(4)))
    env = dict(os.environ)
    env.pop('JAVA_TOOL_OPTIONS', None)

    def first(after, pat, before=1e9):
        for t, s in ev:
            if after <= t <= before and re.search(pat, s):
                return t
        return None

    # K1
    k1, k2 = mark['K1 '], mark['K2 PLAYER']
    e1 = []
    t = first(k1, r'smoke planned', k2)
    n = next((re.search(r'(\d+) open cells', s).group(1) for tt, s in ev if tt == t and 'open cells' in s), '?')
    if t: e1.append((t, f'跃进兵要跨过 {n} 格开阔地、正被玩家看着：班长喊"放烟！"，停火站定准备投烟'))
    t = first(k1, r'smoke thrown', k2)
    if t: e1.append((t + 0.3, '烟弹抛出：落点在跃进路线和玩家之间（模组烟雾弹的替身，烟场是真的）'))
    t = first(k1, r'smoke registered', k2)
    if t: e1.append((t + 0.5, '烟团落地展开（约 2 秒长满，持续 16 秒）；跃进兵在烟后冲向矮墙'))
    clip(mp4, os.path.join(odir, '4b1-1-smoke-bound.mp4'), [(k1 + 1, min(k1 + 26, k2))], '4B1 ① 放烟掩护跃进（摄像机 = 玩家，士兵的目标）', e1, env)
    # K2
    k2s = mark['K2 the player']
    e2 = [(k2s, '玩家自己的烟在中间炸开'), (k2s + 2.5, '烟挡住视线：士兵丢失目标（日志：全员无 aim），转去搜寻最后看见玩家的位置')]
    clip(mp4, os.path.join(odir, '4b1-2-player-smoke.mp4'), [(k2s - 4, k2s + 14)], '4B1 ② 烟挡视线：玩家放烟后士兵看不见他', e2, env)
    # K3
    k3k, end = mark['K3 the player'], mark['DONE']
    e3 = [(k3k, '6 人班被打掉 4 人（存活 2 < 一半）')]
    t = first(k3k - 1, r'shout fall_back')
    if t: e3.append((t, '班长喊"撤！"，离玩家最近的兵朝玩家方向扔烟'))
    t = first(k3k - 1, r'falls back to')
    if t: e3.append((t + 2, '全班（机枪手也撤）往远离玩家方向退约 24 格'))
    th = first(k3k, r'holds its fall-back')
    if th: e3.append((th, '到点：守 30 秒（守点期间不巡逻、不搜寻、不再后退）'))
    tl = first(k3k, r'leaves its fall-back')
    parts = [(k3k - 3, (th or k3k + 15) + 5)]
    if tl:
        e3.append((tl, '30 秒到：回到原扇区继续作战'))
        parts.append((tl - 1, min(tl + 9, end)))
    clip(mp4, os.path.join(odir, '4b1-3-fall-back.mp4'), parts, '4B1 ③ 阵亡过半撤退、守点 30 秒、再回来（中间守点段剪掉）', e3, env)


if __name__ == '__main__':
    main()
