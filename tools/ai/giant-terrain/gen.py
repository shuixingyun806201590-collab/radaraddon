"""Drive a vanilla 1.20.1 dedicated server: locate biomes, forceload an area around each, save, stop. Prints 'AREA biome x z'.
A biome written as name@x:z is located from that point instead of spawn (GT-1 R4: the nearest plains to spawn sits at a mountain foot)."""
import subprocess, sys, time, re, os, threading, queue
srv, java = sys.argv[1], sys.argv[2]
biomes = sys.argv[3].split(',')
half = int(sys.argv[4]) if len(sys.argv) > 4 else 64   # blocks around the found point
p = subprocess.Popen([java, '-Xmx4G', '-jar', 'server.jar', 'nogui'], cwd=srv, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, bufsize=1)
q = queue.Queue()
threading.Thread(target=lambda: [q.put(l) for l in p.stdout], daemon=True).start()
def wait(pat, t=600):
    end = time.time() + t
    while time.time() < end:
        try: l = q.get(timeout=1)
        except queue.Empty: continue
        m = re.search(pat, l)
        if m: return m, l
    return None, None
def cmd(c):
    p.stdin.write(c + '\n'); p.stdin.flush()
wait(r'Done \(')
areas = []
for spec in biomes:
    b, _, at = spec.partition('@')
    if at:
        ax, az = at.split(':')
        cmd(f'execute positioned {ax} 64 {az} run locate biome minecraft:{b}')
    else:
        cmd(f'locate biome minecraft:{b}')
    m, l = wait(r'The nearest minecraft:\S+ is at \[(-?\d+), (~|-?\d+), (-?\d+)\]|Could not find', 300)
    if not m or m.group(1) is None:
        print('NOBIOME', b, flush=True); continue
    x, z = int(m.group(1)), int(m.group(3))
    # move a little into the biome so the area is mostly that biome
    areas.append((b, x, z))
    print('AREA', b, x, z, flush=True)
for b, x, z in areas:
    cmd(f'forceload add {x - half} {z - half} {x + half} {z + half}')
    wait(r'Marked|marked|forceloaded|Chunk', 60)
# give the server time to generate the forceloaded chunks fully
t0 = time.time()
time.sleep(90)
cmd('save-all flush')
wait(r'Saved the game', 300)
cmd('stop')
p.wait(timeout=300)
print('GEN_DONE', round(time.time() - t0), flush=True)
