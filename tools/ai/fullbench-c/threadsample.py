"""台架 C：dhprobe 期间的线程采样（"对 DH 文件线程的占用迹象"）。
用法：python threadsample.py <pid> <seconds> <out.csv> [interval=0.5]
每 interval 秒 jstack 一次，记下名字含 DH / Distant / radaraddon-dh-probe 的线程的状态与栈顶 3 帧，
结束时按"线程名（去掉末尾编号）× 状态"汇总，并统计 probe 线程栈里出现 CompletableFuture.get / FullDataSourceProvider 的比例。
"""
import collections, re, subprocess, sys, time

pid, secs, out = sys.argv[1], float(sys.argv[2]), sys.argv[3]
iv = float(sys.argv[4]) if len(sys.argv) > 4 else 0.5
env = {'PATH': '/usr/bin:/bin', 'JAVA_TOOL_OPTIONS': '', '_JAVA_OPTIONS': ''}
rows, n, t0 = [], 0, time.time()
while time.time() - t0 < secs:
    ts = time.time() - t0
    try:
        txt = subprocess.run(['/usr/lib/jvm/java-17-openjdk-amd64/bin/jstack', pid], capture_output=True, text=True, timeout=20, env=env).stdout
    except Exception as e:
        txt = ''
    n += 1
    for blk in txt.split('\n\n'):
        m = re.match(r'"([^"]+)"', blk.strip())
        if not m:
            continue
        name = m.group(1)
        if not re.search(r'DH|Distant|dh-probe', name):
            continue
        st = re.search(r'java.lang.Thread.State: (\w+)', blk)
        frames = re.findall(r'\tat ([^\(]+)\(', blk)[:3]
        rows.append((round(ts, 2), name, st.group(1) if st else '?', ' < '.join(frames), blk))
    time.sleep(iv)
with open(out, 'w') as f:
    f.write('t,thread,state,top3\n')
    for r in rows:
        f.write(f'{r[0]},"{r[1]}",{r[2]},"{r[3]}"\n')
agg = collections.Counter()
for r in rows:
    agg[(re.sub(r'[\s\-#]*\d+$', '', r[1]), r[2])] += 1
print(f'samples {n} over {secs:.0f} s')
for (name, st), c in sorted(agg.items()):
    print(f'{name:50s} {st:14s} {c:5d}  ({100 * c / n:.0f}% of samples)')
probe = [r for r in rows if 'dh-probe' in r[1]]
if probe:
    wait = sum(1 for r in probe if re.search(r'CompletableFuture|FutureTask|\.get\(', r[4]))
    fsp = sum(1 for r in probe if 'FullDataSource' in r[4] or 'DataSourceProvider' in r[4])
    print(f'probe thread: {len(probe)} samples, waiting on a future {wait}, in DH full-data provider frames {fsp}')
