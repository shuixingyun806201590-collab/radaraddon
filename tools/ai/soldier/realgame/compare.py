"""SOLDIER-4A-S: before / after side by side from two harness runs of the same driver (run.sh.txt), aligned by the driver log.

python3 compare.py <before.mp4> <before rec.txt> <before soldier-test.log> <after.mp4> <after rec.txt> <after soldier-test.log> <out.mp4>
Two parts, each from the same scene marker in both runs: S1 contact (20 s: walk / aim / reload swaps, turns) and S2 blast
(10 s from 1 s before the TNT: prone and up). Left "修复前", right "修复后", 960x540 each, 30 fps, captions burnt in.
"""
import os
import subprocess
import sys
import tempfile

FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
PARTS = [('S1 CONTACT', 0.0, 20, '交火：走↔举枪↔换弹的姿态过渡、转身、开火后坐'),
         ('S2 TNT', -1.0, 10, '炮击：卧倒与起身')]


def marks(rec, log):
    r0 = int(open(rec).read().split()[1])
    out = {}
    for line in open(log, encoding='utf-8'):
        ms, _, text = line.partition(' ')
        for key, *_ in PARTS:
            if text.startswith(key) and key not in out:
                out[key] = (int(ms) - r0) / 1000.0
    return out


def main():
    bmp4, brec, blog, amp4, arec, alog, dst = sys.argv[1:8]
    bm, am = marks(brec, blog), marks(arec, alog)
    env = dict(os.environ)
    env.pop('JAVA_TOOL_OPTIONS', None)
    tmp = tempfile.mkdtemp(prefix='cmp-')
    pieces = []
    for i, (key, off, length, caption) in enumerate(PARTS):
        out = os.path.join(tmp, f'p{i}.mp4')
        label = ("drawbox=x=0:y=0:w=960:h=40:color=black@0.55:t=fill,"
                 f"drawtext=fontfile={FONT}:text='%s':x=10:y=8:fontsize=22:fontcolor=white")
        cap = caption.replace(':', '\\:')
        vf = (f"[0:v]scale=960:540,{label % '修复前（基线）'}[l];[1:v]scale=960:540,{label % '修复后（4A-S）'}[r];"
              f"[l][r]hstack=2,drawbox=x=0:y=500:w=1920:h=40:color=black@0.55:t=fill,"
              f"drawtext=fontfile={FONT}:text='{cap}':x=10:y=508:fontsize=22:fontcolor=white[v]")
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y',
                        '-ss', f'{max(0, bm[key] + off):.2f}', '-t', str(length), '-i', bmp4,
                        '-ss', f'{max(0, am[key] + off):.2f}', '-t', str(length), '-i', amp4,
                        '-filter_complex', vf, '-map', '[v]', '-r', '30', '-c:v', 'libx264', '-preset', 'slow', '-crf', '27',
                        '-pix_fmt', 'yuv420p', '-an', out], check=True, env=env)
        pieces.append(out)
    lst = os.path.join(tmp, 'list.txt')
    with open(lst, 'w') as f:
        for p in pieces:
            f.write(f"file '{p}'\n")
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', lst, '-c', 'copy',
                    '-movflags', '+faststart', dst], check=True, env=env)
    print(f'{dst}: {os.path.getsize(dst) / 1e6:.2f} MB')


if __name__ == '__main__':
    main()
