"""VS 2.3 chunk -> physics voxel conversion with one BlockStateInfo lookup per distinct state (spark 10-21).

VS 2.3.0-beta.10 VSGameUtilsKt.toDenseVoxelUpdate (javap): newDenseTerrainUpdateBuilder(cx,cy,cz); for x,y,z in
0..15 (x outer, z inner): addBlock(x,y,z, cache.get(section.getBlockState(x,y,z))?.second ?: air); build().
VsDenseTerrainFast keeps that order and fallback, asks the cache once per distinct state, self-checks the first
sections against the per-voxel original, and steps aside on any difference or error.
Run: python tools/ai/test_vs_dense_terrain.py
"""
from pathlib import Path
import json
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
FAST = (J / "vs2/VsDenseTerrainFast.java").read_text(encoding="utf-8")
MIX = (J / "mixin/vs/MixinVsDenseVoxelUpdate.java").read_text(encoding="utf-8")
PLUG = (J / "mixin/RadarMixinPlugin.java").read_text(encoding="utf-8")
CFG = json.loads((ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


check('@Inject(method = "toDenseVoxelUpdate", at = @At("HEAD"), cancellable = true, remap = false, require = 0)' in MIX
      and "if (fast != null) cir.setReturnValue(fast);" in MIX, "HEAD, cancels only with a built update")
check("vs.MixinVsDenseVoxelUpdate" in CFG["mixins"], "registered")
gate = PLUG.split('mixinClassName.contains("MixinVsDenseVoxelUpdate")')[1][:400]
check("!VsVersion.isVs24OrNewer()" in gate and "BlockStateInfo$Cache.class" in gate, "VS 2.3 only")
build = FAST.split("public static TerrainUpdate build(")[1].split("\n    }\n")[0]
loops = "for (int x = 0; x < 16; x++) {\n                for (int y = 0; y < 16; y++) {\n                    for (int z = 0; z < 16; z++) {"
check(build.count("for (int x = 0; x < 16; x++)") == 2, "same x-outer, z-inner voxel order (fill and emit)")
check("newDenseTerrainUpdateBuilder(chunkPos.x(), chunkPos.y(), chunkPos.z())" in build and "out.addBlock(x, y, z, types[i++]);" in build
      and "return out.build();" in build, "same builder calls")
check("IdentityHashMap<BlockState, BlockType> memo" in build and "if (state != last)" in build, "one lookup per distinct state")
check("hasOnlyAir" not in build, "no all-air shortcut (cave/void air go through VS's provider)")
check("verified < VERIFY_SECTIONS && !matchesOriginal(section, cache, air, types)" in build and "enabled = false;" in build,
      "self-check against the original; a difference turns it off")
check("catch (Throwable t) {\n            enabled = false;" in build, "any error: VS's own code")
typ = FAST.split("private static BlockType typeOf(")[1].split("\n    }\n")[0]
check("pair == null ? null : pairSecond.invoke(pair)" in typ and "second instanceof BlockType t ? t : air" in typ, "?.second ?: air")
check('System.getProperty("radaraddon.vsDenseFast")' in FAST, "off switch")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} vs_dense_terrain {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
