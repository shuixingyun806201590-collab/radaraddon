"""SOLDIER-ANIM2 (card 4.8): the sample - five kinds, old drawing (RIG=0) left and the rig right, one action each, then 20 s
of the battle2 fight with the rig; Chinese captions; one file, 1280x720, 30 fps.

python3 cut_anim2.py <dir> <out.mp4>
  dir holds anim-k<kind>-r<0|1>.{mp4,rec,test.log} (SCENE=anim KIND=<kind> RIG=<0|1>) and battle2.{mp4,rec,test.log}.
Each kind's part starts at a driver marker of round 0 (or the signs section) and runs PART seconds, both sides from their own
marker (the two runs are the same script).
"""
import os
import subprocess
import sys

FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
PART = 5.0
KINDS = ['步枪兵', '机枪手', '精确射手', '肩扛防空兵', '火箭筒兵']
# kind: (driver marker, lead-in seconds, caption)
PLAN = {0: ('A run (round 0)', 0.3, '跑到墙后停步、蹲下（膝盖、步态、收步）'),
        1: ('A aim, side-step out', 0.5, '举枪侧身横移出墙端、点射（上下身分层、侧倾、后坐在胸部）'),
        2: ('A reload on the move', 0.3, '边走边换弹（下身碎步、上身换弹）'),
        3: ('A sign from the aim', 0.5, '举枪时喊"接敌"：左手打手势，枪不离手；再蹲下'),
        4: ('A throw', 0.5, '扔烟（左手投掷）后卧倒（整个骨架放倒）')}


def marker(rec, log, key):
    r0 = int(open(rec).read().split()[1])
    for line in open(log, encoding='utf-8'):
        ms, _, text = line.rstrip('\n').partition(' ')
        if text.startswith(key):
            return (int(ms) - r0) / 1000.0
    raise SystemExit(f'{log}: no "{key}"')


def esc(t):
    return t.replace(':', '\\:').replace("'", '').replace('%', '\\%')


def text(x, y, s, size=22):
    return f"drawtext=fontfile={FONT}:text='{esc(s)}':x={x}:y={y}:fontsize={size}:fontcolor=white:box=1:boxcolor=black@0.6:boxborderw=6"


def main():
    d, dst = sys.argv[1:3]
    env = dict(os.environ)
    env.pop('JAVA_TOOL_OPTIONS', None)
    tmp = os.path.join(d, 'cut2')
    os.makedirs(tmp, exist_ok=True)
    parts = []
    for k in range(5):
        key, lead, cap = PLAN[k]
        src = {}
        for rig in (0, 1):
            b = f'{d}/anim-k{k}-r{rig}'
            src[rig] = (b + '.mp4', marker(b + '.rec', b + '.test.log', key) - lead)
        fc = (f"[0:v]trim=start={src[0][1]:.2f}:duration={PART},setpts=PTS-STARTPTS,crop=800:450:240:170,scale=640:360[a];"
              f"[1:v]trim=start={src[1][1]:.2f}:duration={PART},setpts=PTS-STARTPTS,crop=800:450:240:170,scale=640:360[b];"
              f"[a][b]hstack,pad=1280:720:0:180,"
              + ','.join([text(10, 10, f'{KINDS[k]}：{cap}', 24), text(10, 140, '现版本（旧画法）'), text(650, 140, '新画法（SOLDIER-ANIM2，默认开启）'),
                          text(10, 660, '同一脚本、同一机位跑两遍，差别只在 -Dradaraddon.soldier.rig 开或关', 20)]))
        out = os.path.join(tmp, f'k{k}.mp4')
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', src[0][0], '-i', src[1][0], '-filter_complex', fc, '-r', '30', '-c:v', 'libx264',
                        '-preset', 'slow', '-crf', '28', '-pix_fmt', 'yuv420p', '-an', out], check=True, env=env)
        parts.append(out)
    b = f'{d}/battle2'
    t0 = marker(b + '.rec', b + '.test.log', 'B friendly squad') + 10
    out = os.path.join(tmp, 'battle2.mp4')
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-ss', f'{t0:.2f}', '-i', b + '.mp4', '-t', '20', '-vf',
                    'scale=1280:720,' + text(10, 10, 'battle2 对战（新画法，敌我各兵种，AI 驱动）', 24), '-r', '30', '-c:v', 'libx264',
                    '-preset', 'slow', '-crf', '30', '-pix_fmt', 'yuv420p', '-an', out], check=True, env=env)
    parts.append(out)
    with open(os.path.join(tmp, 'list.txt'), 'w') as f:
        for p in parts:
            f.write(f"file '{p}'\n")
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', os.path.join(tmp, 'list.txt'), '-c', 'copy',
                    '-movflags', '+faststart', dst], check=True, env=env)
    print(f'{dst}: {os.path.getsize(dst) / 1e6:.2f} MB, {len(parts)} parts')


if __name__ == '__main__':
    main()
