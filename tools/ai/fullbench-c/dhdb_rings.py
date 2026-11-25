"""台架 C：从 DH 2.4.5 的 SQLite（FullData 表）按距离环统计"DH 已生成 / 公开 API 可读"的列占比。

用法：python dhdb_rings.py <DistantHorizons.sqlite> <x> <z> [--ring 256] [--max 4096] [--step 4] [--probe 8,512] [--order xz|zx]
- 先把 .sqlite/.sqlite-wal/.sqlite-shm 拷到临时目录再只读打开（不碰游戏正在写的库）。
- FullData：DetailLevel L（0 = 全精度），PosX/PosZ 以 64·2^L 格为单位；ColumnGenerationStep 为 zstd 压缩的 64×64 字节，0 = 该列未生成。
- 列 (x,z) 在 L 级"有数据" ⇔ 覆盖它的 L 级 section 存在且该列的生成步骤 > 0。
- 公开 API（getColumnDataAtBlockPos）只读 L0（读码结论，见 FM2-1a 卡 §2）⇒"API 可读" = L0 有数据。
- "DH 已生成" = 任一 L 有数据；"仅粗档" = 已生成但 L0 无。
- --probe：按 DhGroundDhProbe 的 16×16 网格（间距 s，以玩家方块坐标为心，按距离排序取前 16/64/256 个）预测 found 数，供与命令输出核对。
依赖：zstandard、numpy（台架 venv）。
"""
import argparse, os, shutil, sqlite3, sys, tempfile
import numpy as np
import zstandard


def load(db):
    tmp = tempfile.mkdtemp(prefix='dhdb-')
    for suf in ('', '-wal', '-shm'):
        if os.path.exists(db + suf):
            shutil.copy2(db + suf, os.path.join(tmp, 'd.sqlite' + suf))
    c = sqlite3.connect(os.path.join(tmp, 'd.sqlite'))
    d = zstandard.ZstdDecompressor()
    secs = {}
    rows = 0
    for L, px, pz, step in c.execute('select DetailLevel, PosX, PosZ, ColumnGenerationStep from FullData'):
        rows += 1
        if step is None:
            arr = np.zeros(4096, np.uint8)
        else:
            raw = d.decompressobj().decompress(step)
            arr = np.frombuffer(raw[:4096], np.uint8).copy() if len(raw) >= 4096 else np.zeros(4096, np.uint8)
        secs[(L, px, pz)] = arr.reshape(64, 64)
    c.close()
    shutil.rmtree(tmp, ignore_errors=True)
    return secs, rows


def has(secs, L, xs, zs, order):
    """bool array: column (xs, zs) has generated data at level L."""
    W = 64 << L
    px, pz = np.floor_divide(xs, W), np.floor_divide(zs, W)
    ix, iz = (xs - px * W) >> L, (zs - pz * W) >> L
    out = np.zeros(xs.shape, bool)
    keys = {}
    for k, (a, b) in enumerate(zip(px.ravel(), pz.ravel())):
        keys.setdefault((int(a), int(b)), []).append(k)
    fx, fz, fo = ix.ravel(), iz.ravel(), out.ravel()
    for (a, b), idx in keys.items():
        s = secs.get((L, a, b))
        if s is None:
            continue
        idx = np.array(idx)
        v = s[fx[idx], fz[idx]] if order == 'xz' else s[fz[idx], fx[idx]]
        fo[idx] = v > 0
    return fo.reshape(xs.shape)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('db'); ap.add_argument('x', type=int); ap.add_argument('z', type=int)
    ap.add_argument('--ring', type=int, default=256); ap.add_argument('--max', type=int, default=4096)
    ap.add_argument('--step', type=int, default=4); ap.add_argument('--probe', default='8,512')
    ap.add_argument('--order', default='xz')
    a = ap.parse_args()
    secs, rows = load(a.db)
    levels = sorted({k[0] for k in secs})
    print(f'# FullData rows {rows}; levels {levels}; per level: ' + ', '.join(f'L{L}={sum(1 for k in secs if k[0] == L)}' for L in levels))
    r = np.arange(-a.max, a.max, a.step) + a.step // 2
    xs, zs = np.meshgrid(a.x + r, a.z + r, indexing='ij')
    dist = np.hypot(xs - a.x, zs - a.z)
    l0 = has(secs, 0, xs, zs, a.order)
    anyl = l0.copy()
    for L in levels:
        if L > 0:
            anyl |= has(secs, L, xs, zs, a.order)
    print(f'# camera {a.x},{a.z}; column grid every {a.step} blocks; ring {a.ring}; order {a.order}')
    print('ring_from,ring_to,columns,dh_generated_pct,api_readable_pct,readable_of_generated_pct,coarse_only_pct')
    for k in range(0, a.max, a.ring):
        m = (dist >= k) & (dist < k + a.ring)
        n = int(m.sum())
        g, l = int((anyl & m).sum()), int((l0 & m).sum())
        print(f'{k},{k + a.ring},{n},{100 * g / n:.1f},{100 * l / n:.1f},{(100 * l / g) if g else float("nan"):.1f},{100 * (g - l) / n:.1f}')
    for s in [int(v) for v in a.probe.split(',') if v]:
        pts = [(a.x + (k % 16 - 8) * s, a.z + (k // 16 - 8) * s) for k in range(256)]
        pts.sort(key=lambda p: (p[0] - a.x) ** 2 + (p[1] - a.z) ** 2)
        px = np.array([p[0] for p in pts]); pz = np.array([p[1] for p in pts])
        f = has(secs, 0, px, pz, a.order)
        print(f'# probe spacing {s}: predicted found 16 -> {int(f[:16].sum())}, 64 -> {int(f[:64].sum())}, 256 -> {int(f.sum())}')


if __name__ == '__main__':
    sys.exit(main())
