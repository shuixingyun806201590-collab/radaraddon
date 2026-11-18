"""SOLDIER-ANIM-P: the peek sample (card 3.5 / 4.5) from two recorded `SCENE=peek ANIMSAMPLE=1` runs (before / after).

python3 cut_peek.py <dir> <out.mp4> [crop] [zoom crop] [wall-end crop]
  dir holds peek-{before,after}.{mp4,rec,test.log,events.log}; crop = w:h:x:y of the recording around the rifleman (default
  640:360:400:250). Three parts, one file, 1280x720 / 30 fps, Chinese captions:
  1. side by side, 20 s from the rifleman's return to cover (left: before - the old brain and the ANIM sample's drawing;
     right: after): each side's brain state live (the driver's "Q state" lines, ms clock) and each peek's first round / way back
     in ticks (the trace lines);
  2. one peek of the after run at 0.25x (the 3rd peek of the pillar segment), phases labelled;
  3. the wall end (one side only): two peeks in a row at normal speed - standing, then kneeling.
"""
import os
import re
import subprocess
import sys

FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
ZH = {'peek': '探身', 'return': '缩回', 'wait': '墙后蹲等', 'engage': '交火（站在外面）', 'angle': '架枪瞄角', 'reload': '换弹',
      'hold': '待命', 'cover': '找掩体', 'hunt': '搜索', 'move': '移动', 'patrol': '巡逻'}


def load(d, v):
    r0 = int(open(os.path.join(d, f'peek-{v}.rec')).read().split()[1])
    states, marks = [], {}
    for line in open(os.path.join(d, f'peek-{v}.test.log'), encoding='utf-8'):
        ms, _, text = line.rstrip('\n').partition(' ')
        t = (int(ms) - r0) / 1000.0
        m = re.match(r'Q state (\w+) t(\d+)', text)
        if m:
            states.append((t, m.group(1)))
        for key, pre in (('back', 'Q back to the pillar'), ('moved', 'Q moved'), ('player', 'Q the player takes')):
            if text.startswith(pre):
                marks[key] = t
    # per peek: its start (the state line) and the trace's first shot / back / home ticks, in order
    trace, cur = [], None
    for line in open(os.path.join(d, f'peek-{v}.events.log'), encoding='utf-8', errors='replace'):
        m = re.search(r'\[Soldier\] peek \d+ (start|shot|back|home)(?: \+(\d+))?', line)
        if not m:
            continue
        if m.group(1) == 'start':
            cur = {}
            trace.append(cur)
        elif cur is not None and m.group(2) and m.group(1) not in cur:
            cur[m.group(1)] = int(m.group(2))
    starts = [t for t, st in states if st == 'peek']
    peeks = [dict(t=t, **(trace[i] if i < len(trace) else {})) for i, t in enumerate(starts)]
    return os.path.join(d, f'peek-{v}.mp4'), states, marks, peeks


def esc(s):
    return s.replace(':', '\\:').replace("'", '').replace('%', '\\%')


def label(x, y, text, a, b, size=24):
    return (f"drawtext=fontfile={FONT}:text='{esc(text)}':x={x}:y={y}:fontsize={size}:fontcolor=white:box=1:boxcolor=black@0.55:boxborderw=6"
            f":enable='between(t,{a:.2f},{b:.2f})'")


def side_filters(states, peeks, t0, dur, x0):
    f = []
    for i, (t, st) in enumerate(states):
        nxt = states[i + 1][0] if i + 1 < len(states) else t + 999
        a, b = t - t0, min(nxt, t0 + dur) - t0
        if b > 0 and a < dur:
            f.append(label(x0 + 10, 60, '状态：' + ZH.get(st, st), max(0, a), b))
    for p in peeks:
        a = p['t'] - t0
        if 0 <= a < dur and 'shot' in p:
            txt = f"首发 +{p['shot']} tick" + (f"，回到掩体 +{p['home']} tick" if 'home' in p else '，没有缩回')
            f.append(label(x0 + 10, 100, txt, a, min(dur, a + 2.5), 20))
    return f


def main():
    d, dst = sys.argv[1:3]
    w, h, cx, cy = (int(v) for v in (sys.argv[3] if len(sys.argv) > 3 else '640:360:400:250').split(':'))
    # the close parts (slow motion, kneel turns): a tighter crop around the soldier
    zw, zh, zx, zy = (int(v) for v in (sys.argv[4] if len(sys.argv) > 4 else f'{w // 2}:{h // 2}:{cx + w // 4}:{cy + h // 4}').split(':'))
    # the wall end (part 3) sits left of the pillar: its own crop (default: the zoom crop moved left by 160)
    ww, wh, wx, wy = (int(v) for v in (sys.argv[5] if len(sys.argv) > 5 else f'{zw}:{zh}:{zx - 160}:{zy - 10}').split(':'))
    env = dict(os.environ)
    env.pop('JAVA_TOOL_OPTIONS', None)
    tmp = os.path.join(d, 'cut')
    os.makedirs(tmp, exist_ok=True)
    for f in ('p1.mp4', 'p2.mp4', 'p3.mp4'):
        if os.path.exists(os.path.join(tmp, f)):
            os.remove(os.path.join(tmp, f))
    bmp4, bst, bmk, bpk = load(d, 'before')
    amp4, ast, amk, apk = load(d, 'after')
    dur = 20.0
    tb, ta = bmk['back'] + 0.5, amk['back'] + 0.5
    # 1 side by side
    vf = (f"[0:v]trim={tb:.2f}:{tb + dur:.2f},setpts=PTS-STARTPTS,crop={w}:{h}:{cx}:{cy},scale=640:360[l];"
          f"[1:v]trim={ta:.2f}:{ta + dur:.2f},setpts=PTS-STARTPTS,crop={w}:{h}:{cx}:{cy},scale=640:360[r];"
          f"[l][r]hstack,pad=1280:720:0:180,")
    parts = [label(10, 10, '修改前：原 AI（探身后转交火，站在外面一直打）+ 原样片画法', 0, dur, 20),
             label(650, 10, '修改后：探身一点射即缩回，墙后蹲等再换边出（ANIM-P）', 0, dur, 20)]
    parts += [f.replace("y=60", "y=200").replace("y=100", "y=240") for f in side_filters(bst, bpk, tb, dur, 0)]
    parts += [f.replace("y=60", "y=200").replace("y=100", "y=240") for f in side_filters(ast, apk, ta, dur, 640)]
    parts.append(label(10, 660, '同一场景：步枪手在单柱后（两侧可出），目标是 19 格外不动不还手的对方步枪兵；左右同时间轴', 0, dur, 20))
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', bmp4, '-i', amp4, '-filter_complex', vf + ','.join(parts),
                    '-r', '30', '-c:v', 'libx264', '-preset', 'slow', '-crf', '30', '-pix_fmt', 'yuv420p', '-an',
                    os.path.join(tmp, 'p1.mp4')], check=True, env=env)
    # 2 slow motion: the 3rd peek of the pillar segment (after)
    pil = [p for p in apk if p['t'] < amk.get('moved', 1e9)]
    p = pil[min(2, len(pil) - 1)]
    a0 = p['t'] - 0.3
    end = p['t'] + (p.get('home', 20) + 8) / 20.0
    span = end - a0
    lab = [label(10, 10, '慢放 0.25 倍：一次探身（修改后）', 0, span * 4, 22)]
    phases = [(0.3, 0.3 + 0.05, '姿态先变：举枪（带过冲）'), (0.35, 0.3 + (p.get('shot', 8)) / 20.0, '上身侧倾 + 平移出墙角，枪已到位'),
              (0.3 + p.get('shot', 8) / 20.0, 0.3 + p.get('back', 12) / 20.0, f"开火：点射 2–3 发（首发 +{p.get('shot', '?')} tick），后坐带枪和双臂"),
              (0.3 + p.get('back', 12) / 20.0, 0.3 + p.get('home', 14) / 20.0 + 0.1, f"缩回：枪口上抬，比出去更快（回到掩体 +{p.get('home', '?')} tick）"),
              (0.3 + p.get('home', 14) / 20.0 + 0.1, span, '墙后蹲等 20–40 tick，下一次换另一边出')]
    for k, (a, b, txt) in enumerate(phases):
        b = min(b, phases[k + 1][0]) if k + 1 < len(phases) else b
        lab.append(label(10, 660, txt, a * 4, b * 4 - 0.01, 24))
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-ss', f'{a0:.2f}', '-t', f'{span:.2f}', '-i', amp4, '-vf',
                    f"crop={zw}:{zh}:{zx}:{zy},scale=1280:720:flags=lanczos,setpts=4*PTS,fps=30," + ','.join(lab),
                    '-c:v', 'libx264', '-preset', 'slow', '-crf', '30', '-pix_fmt', 'yuv420p', '-an', os.path.join(tmp, 'p2.mp4')], check=True, env=env)
    # 3 the wall end: two peeks in a row (stand, then kneel)
    wal = [q for q in apk if amk.get('moved', 1e9) <= q['t'] < amk.get('player', 1e9)]
    if len(wal) >= 3:
        b0, b1 = wal[1]['t'] - 0.5, wal[2]['t'] + 1.5
        lab = [label(10, 10, '墙端（只有一侧能出）：同一侧连续探身，站姿与跪姿交替', 0, b1 - b0, 22),
               label(10, 660, '同一侧：这一次与上一次一站一跪（客户端按同侧次数的奇偶选）', 0, b1 - b0, 22)]
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-ss', f'{b0:.2f}', '-i', amp4, '-t', f'{b1 - b0:.2f}', '-vf',
                        f"crop={ww}:{wh}:{wx}:{wy},scale=1280:720:flags=lanczos,fps=30," + ','.join(lab),
                        '-c:v', 'libx264', '-preset', 'slow', '-crf', '30', '-pix_fmt', 'yuv420p', '-an', os.path.join(tmp, 'p3.mp4')], check=True, env=env)
    parts = [os.path.join(tmp, f) for f in ('p1.mp4', 'p2.mp4', 'p3.mp4') if os.path.exists(os.path.join(tmp, f))]
    with open(os.path.join(tmp, 'list.txt'), 'w') as f:
        for q in parts:
            f.write(f"file '{q}'\n")
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', os.path.join(tmp, 'list.txt'), '-c', 'copy',
                    '-movflags', '+faststart', dst], check=True, env=env)
    print(f'{dst}: {os.path.getsize(dst) / 1e6:.2f} MB, parts {len(parts)}')


if __name__ == '__main__':
    main()
