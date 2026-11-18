"""SOLDIER-4A: cut the four scene clips out of one harness recording (run.sh.txt) by the driver's log (soldier-test.log).

python3 cut.py <soldier-run.mp4> <rec.txt> <soldier-test.log> <out dir>
Each clip: 1280x720, 20 fps, H.264 CRF 25, a caption (scene + what to look for) burnt in at the top left.
"""
import os
import subprocess
import sys

FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
# (file, log marker, offset from the marker in s, length in s, caption)
CLIPS = [
    ('4a-1-shouts-gestures.mp4', 'S1 CONTACT', 0.0, 25,
     '1 喊话字幕与手势：4 人班发现南边 8 格的玩家（摄像机）|头顶字幕 前面有人 / 包过去 / 掩护我 / 掩护你 / 换弹，班长举手示意'),
    ('4a-2-blast-prone-cover.mp4', 'S2 TNT', -3.0, 20,
     '2 爆炸：玩家隐身（无目标），班东 14 格 TNT 爆炸|喊“炮击！趴下！” → 全班卧倒 2-4 s → 起身找背离爆点的掩体蹲下'),
    ('4a-3-aircraft-roof.mp4', 'S3 AIRCRAFT', 0.0, 22,
     '3 低空飞机（替身：方块展示 + 碰撞盒，离地 10 格）飞过|喊“无人机！” → 全班蹲下，找有顶的格子（北侧长顶棚）'),
    ('4a-4-rifle-suppression.mp4', 'S4 SUPPRESSION', -0.5, 25,
     '4 步枪压制：玩家在墙后 28 格露头 2 s 后隐身，机位移到侧面|一个火力组跃进时，另一组步枪手喊“压制！”，对最后见到的位置打 3 发点射'),
]


def main():
    mp4, rec, log, out = sys.argv[1:5]
    os.makedirs(out, exist_ok=True)
    rec0 = int(open(rec).read().split()[1])
    marks = {}
    for line in open(log, encoding='utf-8'):
        ms, _, text = line.partition(' ')
        for _, key, *_ in CLIPS:
            if text.startswith(key) and key not in marks:
                marks[key] = (int(ms) - rec0) / 1000.0
    env = dict(os.environ)
    env.pop('JAVA_TOOL_OPTIONS', None)
    for name, key, off, length, caption in CLIPS:
        if key not in marks:
            print('missing marker', key)
            continue
        start = max(0.0, marks[key] + off)
        l1, l2 = (c.replace(':', '\\:').replace("'", '') for c in caption.split('|'))
        vf = ("drawbox=x=0:y=0:w=1280:h=60:color=black@0.55:t=fill,"
              f"drawtext=fontfile={FONT}:text='{l1}':x=10:y=7:fontsize=21:fontcolor=white,"
              f"drawtext=fontfile={FONT}:text='{l2}':x=10:y=33:fontsize=21:fontcolor=white,"
              f"drawtext=fontfile={FONT}:text='%{{pts\\:hms}}':x=w-110:y=h-30:fontsize=18:fontcolor=white:box=1:boxcolor=black@0.5")
        dst = os.path.join(out, name)
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-ss', f'{start:.2f}', '-i', mp4, '-t', str(length), '-vf', vf,
                        '-r', '20', '-c:v', 'libx264', '-preset', 'slow', '-crf', '25', '-pix_fmt', 'yuv420p', '-an',
                        '-movflags', '+faststart', dst], check=True, env=env)
        print(f'{name}: {start:.1f}s +{length}s, {os.path.getsize(dst) / 1e6:.2f} MB')


if __name__ == '__main__':
    main()
