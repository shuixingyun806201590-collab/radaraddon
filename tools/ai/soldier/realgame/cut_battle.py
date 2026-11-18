"""SOLDIER-4D2a: the squad-against-squad clip from one harness run (SCENE=battle), captions placed by the driver's log.

python3 cut_battle.py <soldier-run.mp4> <rec.txt> <soldier-test.log> <run.out> <out.mp4>
From the friendly squad's spawn to 5 s after one side is gone (at most 2 min); 1280x720, 30 fps; captions in two rows when they overlap. Captions: a standing title, then
one line per event (first contact and flank call-outs from the [Soldier] shout lines; every death from the P lines' alive counts;
the camera moves; the player standing in front of a friendly soldier), each shown 6 s.
"""
import datetime
import os
import re
import subprocess
import sys

FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'


def main():
    mp4, rec, log, out, dst = sys.argv[1:6]
    r0 = int(open(rec).read().split()[1])
    events, start, end, prev = [], None, None, None
    for line in open(log, encoding='utf-8'):
        ms, _, text = line.partition(' ')
        t = (int(ms) - r0) / 1000.0
        if text.startswith('B friendly squad'):
            start = t
        elif text.startswith('B camera behind the player'):
            events.append((t, '镜头切到友方班身后'))
        elif text.startswith('B camera behind the campaign'):
            events.append((t, '镜头切到敌方班身后；玩家血量仍为 20（友方子弹没有伤到玩家）'))
        elif text.startswith('B player'):
            events.append((t, '玩家（隐身、生存模式）站到友方兵枪口前 2 格：友方子弹穿过玩家'))
        elif text.startswith('B one side is gone'):
            end = t + 5
        m = re.search(r'alive E(\d+) F(\d+)', text)
        if m:
            cur = (int(m.group(1)), int(m.group(2)))
            if prev and cur != prev:
                who = '敌方' if cur[0] < prev[0] else '友方'
                left = cur[0] if who == '敌方' else cur[1]
                events.append((t, f'{who}倒下一人（剩 敌 {cur[0]} / 友 {cur[1]}）' + ('，同班队友喊"倒了一个！"' if left > 0 else '，该方全灭')))
            prev = cur
    # first call-outs (wall clock in run.out -> seconds into the recording)
    day = datetime.datetime.fromtimestamp(r0 / 1000, datetime.timezone.utc).date()   # the game logs wall clock in UTC here
    seen = set()
    for line in open(out, encoding='utf-8', errors='replace'):
        m = re.match(r'\[(\d\d):(\d\d):(\d\d)\].*\[Soldier\] shout (\w+) by', line)
        if not m or m.group(4) in seen or m.group(4) not in ('contact', 'flank', 'moving'):
            continue
        seen.add(m.group(4))
        wall = datetime.datetime.combine(day, datetime.time(int(m.group(1)), int(m.group(2)), int(m.group(3))), datetime.timezone.utc).timestamp()
        t = wall - r0 / 1000.0 + 0.5
        events.append((t, {'contact': '双方互相发现：喊"前面有人！"，班长举手示意，开火',
                           'flank': '两边都派人从侧面包抄（"包过去！"）',
                           'moving': '交替跃进："掩护我！" / "掩护你！"'}[m.group(4)]))
    start = max(0.0, start - 0.5)
    end = min(end or start + 120, start + 120)
    title = '友方班（南，头顶蓝色"友"字）对敌方攻城班（北），两条掩体线相距 30 格；同一套步兵 AI'
    vf = [f"drawbox=x=0:y=0:w=1280:h=40:color=black@0.55:t=fill,drawtext=fontfile={FONT}:text='{title}':x=10:y=10:fontsize=21:fontcolor=white"]
    busy = [-1.0, -1.0]   # two caption rows (bottom, above it): when each is free again
    for t, text in sorted(events):
        a, b = t - start, t - start + 6
        if b < 0 or a > end - start:
            continue
        row = 0 if busy[0] <= a else 1 if busy[1] <= a else 0
        busy[row] = b
        y = 672 - row * 44
        cap = text.replace(':', '\\:').replace("'", '')
        vf.append(f"drawbox=x=0:y={y}:w=1280:h=42:color=black@0.55:t=fill:enable='between(t,{a:.1f},{b:.1f})',"
                  f"drawtext=fontfile={FONT}:text='{cap}':x=12:y={y + 10}:fontsize=22:fontcolor=white:enable='between(t,{a:.1f},{b:.1f})'")
    env = dict(os.environ)
    env.pop('JAVA_TOOL_OPTIONS', None)
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-ss', f'{start:.2f}', '-i', mp4, '-t', f'{end - start:.1f}',
                    '-vf', ','.join(vf), '-r', '30', '-c:v', 'libx264', '-preset', 'slow', '-crf', '28',
                    '-pix_fmt', 'yuv420p', '-an', '-movflags', '+faststart', dst], check=True, env=env)
    print(f'{dst}: {start:.1f}s +{end - start:.1f}s, {os.path.getsize(dst) / 1e6:.2f} MB, {len(events)} captions')


if __name__ == '__main__':
    main()
