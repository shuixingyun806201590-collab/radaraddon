#!/usr/bin/env python3
"""spark OrwYZ1kC28 (11-01): TPS fell to 6-13 in the last 10 minutes.
33% of the server thread was the ControlCraft camera distance ray (VS clipIncludeShips) forcing blocking chunk
loads/generation; ~3.7% was Create arms simulating inserts into cannon mounts every tick (MountReload).

Checks: mixin wiring + registration, a Python port of the chunk-grid DDA against brute-force sampling,
the arm rejection cache, and mutants. MC/VS/ControlCraft are not available offline; compile/live NOT_RUN.
"""
import json, math, random, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


def cam_rows(src):
    return [
        ('method = "clipBlock(Z)Lnet/minecraft/world/phys/BlockHitResult;"' in src
         and "RaycastUtilsKt;clipIncludeShips(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ClipContext;ZLjava/lang/Long;)Lnet/minecraft/world/phys/BlockHitResult;" in src,
         "camera: redirects the VS ray in clipBlock(boolean) (descriptor from controlcraft-2.24.13 javap)"),
        ("level.isClientSide()" in src.split("radaraddon$clipLoadedOnly")[1].split("Vec3 from")[0],
         "camera: client untouched"),
        ("getChunkSource().getChunkNow(cx, cz) == null" in src, "camera: loaded check never loads a chunk"),
        ("if (t >= 1.0) {" in src, "camera: fully loaded ray is unchanged"),
        ("BlockHitResult.miss(to, Direction.getNearest(back.x, back.y, back.z), BlockPos.containing(to))" in src,
         "camera: truncated miss reports the original end (distance signal unchanged)"),
        ("hit.getType() != HitResult.Type.MISS" in src, "camera: real hits before the unloaded chunk are kept"),
        ("import com.yourname" not in src, "camera: mixin does not hard-reference radaraddon"),
    ]


def reload_rows(src):
    return [
        ("if (simulate && recentlyRejected(mountBe, stack)) {" in src, "arm: simulated insert checks the miss cache first"),
        ("if (simulate) {\n\t\t\t\trememberSimulation(mountBe, stack, left);" in src, "arm: only simulations are remembered"),
        ("miss.item() == stack.getItem() && mountBe.getLevel().getGameTime() < miss.until()" in src,
         "arm: cache is per mount + item and expires"),
        ("left.getCount() < stack.getCount()) {\n\t\t\tm.remove(key);" in src, "arm: an accepted simulation clears the miss"),
        ("static final int MISS_TICKS = 20;" in src, "arm: at most 1 s delay"),
        (src.count("mountBe.getLevel().isClientSide()") == 2, "arm: cache is server-only"),
    ]


def dda(loaded, fx, fz, tx, tz, max_cells=4096):
    """Python port of MixinCameraClipLoadedChunks.radar$loadedFraction."""
    x0, z0 = fx / 16.0, fz / 16.0
    dx, dz = tx / 16.0 - x0, tz / 16.0 - z0
    cx, cz = math.floor(x0), math.floor(z0)
    ex, ez = math.floor(x0 + dx), math.floor(z0 + dz)
    sx = 1 if dx > 0 else -1
    sz = 1 if dz > 0 else -1
    inf = float("inf")
    tdx = 1.0 / abs(dx) if dx != 0 else inf
    tdz = 1.0 / abs(dz) if dz != 0 else inf
    tmx = ((cx + 1 - x0) if dx > 0 else (x0 - cx)) * tdx if dx != 0 else inf
    tmz = ((cz + 1 - z0) if dz > 0 else (z0 - cz)) * tdz if dz != 0 else inf
    entry = 0.0
    for _ in range(max_cells):
        if (cx, cz) not in loaded:
            return entry
        if cx == ex and cz == ez:
            return 1.0
        if tmx < tmz:
            entry = tmx; tmx += tdx; cx += sx
        else:
            entry = tmz; tmz += tdz; cz += sz
        if entry >= 1.0:
            return 1.0
    return entry


def brute(loaded, fx, fz, tx, tz, n=20000):
    for i in range(n + 1):
        t = i / n
        x, z = fx + (tx - fx) * t, fz + (tz - fz) * t
        if (math.floor(x / 16), math.floor(z / 16)) not in loaded:
            return t
    return 1.0


cam = (J / "mixin/controlcraft/MixinCameraClipLoadedChunks.java").read_text(encoding="utf-8")
mr = (J / "bread/cannon/MountReload.java").read_text(encoding="utf-8")
for ok, what in cam_rows(cam) + reload_rows(mr):
    check(ok, what)
cfg = json.loads((ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))
check("controlcraft.MixinCameraClipLoadedChunks" in cfg.get("mixins", []), "camera mixin registered (common list)")
plugin = (J / "mixin/RadarMixinPlugin.java").read_text(encoding="utf-8")
check('contains("MixinCameraClipLoadedChunks")' in plugin and "camera/CameraBlockEntity.class" in plugin,
      "camera mixin gated on ControlCraft camera + VS raycast classes")
check(re.search(r"^record MountInsertMiss\(", (J / "bread/cannon/MountInsertMiss.java").read_text(encoding="utf-8"), re.M) is not None,
      "arm miss memo is a top-level record")

rng = random.Random(1101)
bad = 0
for _ in range(400):
    loaded = {(x, z) for x in range(-20, 21) for z in range(-20, 21) if rng.random() < 0.85}
    loaded.add((0, 0))
    fx, fz = rng.uniform(0, 16), rng.uniform(0, 16)
    ang, r = rng.uniform(0, 2 * math.pi), rng.uniform(1, 300)
    tx, tz = fx + r * math.cos(ang), fz + r * math.sin(ang)
    a, b = dda(loaded, fx, fz, tx, tz), brute(loaded, fx, fz, tx, tz)
    if abs(a - b) > 2.0 / 20000 + 1e-9:
        bad += 1
check(bad == 0, f"DDA matches brute-force sampling on 400 random rays ({bad} mismatches)")
full = {(x, z) for x in range(-30, 31) for z in range(-30, 31)}
check(dda(full, 3, 3, 3 + 256, 3) == 1.0, "DDA: fully loaded 256-block ray returns 1")
check(dda(full - {(5, 0)}, 3, 3, 3 + 256, 3) == (80 - 3) / 256, "DDA: stops exactly at the unloaded chunk border")
check(dda(full, 5, 5, 5, 5 + 0.0) == 1.0, "DDA: zero-length ray")

mutants = {
    "client too": (cam_rows, cam, "level == null || ctx == null || level.isClientSide()", "level == null || ctx == null"),
    "loading check": (cam_rows, cam, "getChunkSource().getChunkNow(cx, cz) == null", "!level.hasChunk(cx, cz)"),
    "miss at cut": (cam_rows, cam, "BlockHitResult.miss(to,", "BlockHitResult.miss(from,"),
    "cache real inserts": (reload_rows, mr, "if (simulate) {\n\t\t\t\trememberSimulation", "if (true) {\n\t\t\t\trememberSimulation"),
    "never expires": (reload_rows, mr, " && mountBe.getLevel().getGameTime() < miss.until()", ""),
}
for name, (rows, src, a, b) in mutants.items():
    m = src.replace(a, b, 1)
    check(m != src and not all(ok for ok, _ in rows(m)), f"mutant caught: {name}")

print(f"test_perf_spark_1101: {'PASS' if not fails else 'FAIL'} ({fails} failed); compile/live NOT_RUN")
sys.exit(1 if fails else 0)
