"""SOLDIER-ANIM: the sample's old / new side by side from two runs of SCENE=anim (switch off / on), aligned at the driver's
"A run" marker; Chinese captions per action from the driver log.

python3 compare_anim.py <old.mp4> <old rec> <old log> <new.mp4> <new rec> <new log> <out.mp4>
Left "现版本", right "新做法（膝盖 + 上下身分层，样片）", 960x540 each -> 1600x450, 30 fps.
"""
import os
import subprocess
import sys

FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
CAPS = [('A run', '持枪跑动约 10 格'), ('A crouch behind the wall', '冲到墙后停下、蹲下'),
        ('A aim, side-step out', '举枪，侧身横移出墙端（边走边瞄）'), ('A shot', '开火（后坐）'),
        ('A back behind the wall', '缩回墙后蹲下'), ('A crouched reload', '蹲着换弹'), ('A hold', '持枪待机')]


def marks(rec, log):
    r0 = int(open(rec).read().split()[1])
    out = []
    for line in open(log, encoding='utf-8'):
        ms, _, text = line.rstrip('\n').partition(' ')
        out.append(((int(ms) - r0) / 1000.0, text))
    return out


def esc(t):
    return t.replace(':', '\\:').replace("'", '')


def main():
    omp4, orec, olog, nmp4, nrec, nlog, dst = sys.argv[1:8]
    om, nm = marks(orec, olog), marks(nrec, nlog)
    o0 = next(t for t, s in om if s.startswith('A run')) - 0.5
    n0 = next(t for t, s in nm if s.startswith('A run')) - 0.5
    end = next(t for t, s in nm if s.startswith('DONE')) - n0 - 1.0
    caps, seen = [], set()
    for t, s in nm:
        for key, text in CAPS:
            if s == key or (key == 'A shot' and s == 'A shot'):
                if key == 'A shot' and 'A shot' in seen:
                    continue
                seen.add(key)
                caps.append((t - n0, text))
    vf = []
    for i, (a, text) in enumerate(caps):
        b = caps[i + 1][0] if i + 1 < len(caps) else end
        vf.append(f"drawbox=x=0:y=408:w=1600:h=42:color=black@0.6:t=fill:enable='between(t,{a:.2f},{b:.2f})',"
                  f"drawtext=fontfile={FONT}:text='{esc(text)}':x=12:y=416:fontsize=24:fontcolor=white:enable='between(t,{a:.2f},{b:.2f})'")
    lab = (f"drawtext=fontfile={FONT}:text='现版本':x=12:y=10:fontsize=24:fontcolor=white:box=1:boxcolor=black@0.6,"
           f"drawtext=fontfile={FONT}:text='新做法（膝盖 + 上下身分层，样片）':x=812:y=10:fontsize=24:fontcolor=white:box=1:boxcolor=black@0.6")
    env = dict(os.environ)
    env.pop('JAVA_TOOL_OPTIONS', None)
    fc = (f"[0:v]trim=start={o0:.2f}:duration={end:.2f},setpts=PTS-STARTPTS,crop=800:450:240:170,scale=800:450[a];"
          f"[1:v]trim=start={n0:.2f}:duration={end:.2f},setpts=PTS-STARTPTS,crop=800:450:240:170,scale=800:450[b];"
          f"[a][b]hstack," + lab + ("," + ",".join(vf) if vf else ""))
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', omp4, '-i', nmp4, '-filter_complex', fc, '-r', '30', '-c:v', 'libx264',
                    '-preset', 'slow', '-crf', '26', '-pix_fmt', 'yuv420p', '-an', '-movflags', '+faststart', dst], check=True, env=env)
    print(f'{dst}: {end:.1f} s, {os.path.getsize(dst) / 1e6:.2f} MB')


if __name__ == '__main__':
    main()
