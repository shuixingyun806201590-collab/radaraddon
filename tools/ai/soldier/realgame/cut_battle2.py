"""SOLDIER-4B3: the battle2 clip (card 4.11) from one recorded harness run (SCENE=battle2), captions from the logs.

python3 cut_battle2.py <soldier-run.mp4> <rec.txt> <soldier-test.log> <latest.log> <out.mp4>
From the friendly squad's spawn, at most 110 s; 1280x720, 30 fps; captions (Chinese) in three rows (dropped when all are busy), each shown 6 s, events at least
8 s apart per kind:
  - a burst sum dealt ("npc hit ... hits N dealt D", N >= 2): N rounds added up and dealt once;
  - a soldier going out of cover to peek at a wall end (P lines: state peek near a wall) and back (return);
  - a soldier under half health that stays in place (health < 10 for 5 s, no advance): no move up;
  - a hunt that ends standing next to a wall (hunt -> hold / angle within 1.5 blocks of a wall): stops at a firing position;
  - every death (the P lines' alive counts).
The log's wall clock (UTC) is mapped onto the recording by rec.txt. Player names / IPs are not in the lines used.
"""
import datetime
import os
import re
import subprocess
import sys

sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..'))
from beh_stats import near_wall, walls_battle2  # noqa: E402

FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'


def main():
    mp4, rec, log, latest, dst = sys.argv[1:6]
    r0 = int(open(rec).read().split()[1])
    walls = walls_battle2()
    events, start, end, prev, last = [], None, None, None, {}
    state, since_weak, weak_done, hunting = {}, {}, set(), {}

    def add(t, kind, text, gap=8):
        if t - last.get(kind, -99) < gap:
            return
        last[kind] = t
        events.append((t, text))

    for line in open(log, encoding='utf-8'):
        ms, _, text = line.rstrip('\n').partition(' ')
        t = (int(ms) - r0) / 1000.0
        if text.startswith('B friendly squad'):
            start = t
        elif text.startswith('B one side is gone'):
            end = t + 5
        m = re.search(r'alive E(\d+) F(\d+)', text)
        if m:
            cur = (int(m.group(1)), int(m.group(2)))
            if prev and cur != prev:
                who = '敌方' if cur[0] < prev[0] else '友方'
                events.append((t, f'{who}倒下一人（剩 敌 {cur[0]} / 友 {cur[1]}）'))
            prev = cur
        if not text.startswith('P '):
            continue
        for q in text.split(' | ')[1:]:
            u = re.match(r'([EF])(\d+) k(\d) p(\d+) (-?[\d.]+),(-?[\d.]+) h([\d.]+) los\S cov\S st(\w+)', q)
            if not u:
                continue
            side, i, k, p, x, z, h, st = u.groups()
            key, x, z, h = side + i, float(x), float(z), float(h)
            who = '敌兵' if side == 'E' else '友方兵'
            was = state.get(key)
            if st == 'peek' and was != 'peek' and near_wall(x, z, walls, 2.0):
                add(t, 'peek', f'{who}从墙端射击位侧身探出（探身格），看一眼 / 打一个点射')
            if st == 'return' and was == 'peek':
                add(t, 'return', f'{who}缩回掩体格')
            if st == 'hunt':
                hunting[key] = t
            if was == 'hunt' and st in ('hold', 'angle') and near_wall(x, z, walls, 1.5):
                add(t, 'hunt', f'{who}追丢失的敌兵：只追到最近的射击位就停下（不穿过开阔地）')
            if h < 10 and st not in ('advance',):
                since_weak.setdefault(key, t)
                if t - since_weak[key] >= 5 and key not in weak_done:
                    weak_done.add(key)
                    add(t, 'weak', f'{who}血量 {h:.0f}/20（低于一半）：不再向前跃进', gap=0)
            state[key] = st
    day = datetime.datetime.fromtimestamp(r0 / 1000, datetime.timezone.utc).date()
    for line in open(latest, encoding='utf-8', errors='replace'):
        m = re.match(r'\[\d+\w+\d+ (\d\d):(\d\d):(\d\d)\.\d+\].*\[Soldier\] npc hit \d+ side (\d) -> \d+ side \d dmg ([\d.]+) hits (\d+) dealt ([\d.]+)', line)
        if not m or int(m.group(6)) < 2:
            continue
        wall = datetime.datetime.combine(day, datetime.time(int(m.group(1)), int(m.group(2)), int(m.group(3))), datetime.timezone.utc).timestamp()
        t = wall - r0 / 1000.0 + 0.5
        who = '敌兵' if m.group(4) == '0' else '友方兵'
        add(t, 'burst', f'连发合计：{who}一次连发命中 {m.group(6)} 发，合计 {float(m.group(5)):.1f} 伤害一次结算（实际扣血 {float(m.group(7)):.1f}）')
    start = max(0.0, (start or 0) - 0.5)
    end = min(end or start + 110, start + 110)
    title = 'SOLDIER-4B3 battle2：掩体纪律（射击位探身、连发合计、残血不冲、追兵限距），敌我同一套 AI'
    vf = [f"drawbox=x=0:y=0:w=1280:h=40:color=black@0.55:t=fill,drawtext=fontfile={FONT}:text='{title}':x=10:y=10:fontsize=20:fontcolor=white"]
    busy = [-1.0, -1.0, -1.0]   # three rows: a caption never covers another
    shown = 0
    for t, text in sorted(events):
        a, b = t - start, t - start + 6
        if b < 0 or a > end - start:
            continue
        free = [r for r in range(3) if busy[r] <= a]
        if not free:
            continue
        row = free[0]
        busy[row] = b
        y = 672 - row * 44
        cap = text.replace(':', '\\:').replace("'", '')
        vf.append(f"drawbox=x=0:y={y}:w=1280:h=42:color=black@0.55:t=fill:enable='between(t,{a:.1f},{b:.1f})',"
                  f"drawtext=fontfile={FONT}:text='{cap}':x=12:y={y + 10}:fontsize=21:fontcolor=white:enable='between(t,{a:.1f},{b:.1f})'")
        shown += 1
    env = dict(os.environ)
    env.pop('JAVA_TOOL_OPTIONS', None)
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-ss', f'{start:.2f}', '-i', mp4, '-t', f'{end - start:.1f}',
                    '-vf', ','.join(vf), '-r', '30', '-c:v', 'libx264', '-preset', 'slow', '-crf', '30',
                    '-pix_fmt', 'yuv420p', '-an', '-movflags', '+faststart', dst], check=True, env=env)
    print(f'{dst}: {start:.1f}s +{end - start:.1f}s, {os.path.getsize(dst) / 1e6:.2f} MB, {shown} captions')


if __name__ == '__main__':
    main()
