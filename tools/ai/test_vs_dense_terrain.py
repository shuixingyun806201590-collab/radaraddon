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
build = FAST.split("public static TerrainUpdate build(")[1].split("/** Per voxel,")[0]
loops = "for (int x = 0; x < 16; x++) {\n                for (int y = 0; y < 16; y++) {\n                    for (int z = 0; z < 16; z++) {"
check("types[((k & 15) << 8) | ((k >> 8) << 4) | ((k >> 4) & 15)] = t;" in FAST and "int id = storage.get(k);" in FAST
      and "storage.getSize() != 4096" in FAST and "getAll(" not in build,
      "packed-id read (index = y<<8 | z<<4 | x) lands in VS's x-outer, z-inner slots; getAll (distinct states only, 10-25) is gone")
check("rawOk = false;" in FAST and "readVoxels(section, cache, air, types);" in build,
      "a storage read that fails the self-check falls back to the verified per-voxel read, not to VS for good")
check("if (!section.getStates().maybeHas(new VsDenseOther(first)))" in build and "uniform = typeOfMemo(cache, first, air);" in build,
      "one-state palettes use the actual VS type directly, including air variants and water")
check("newDenseTerrainUpdateBuilder(chunkPos.x(), chunkPos.y(), chunkPos.z())" in build and "out.addBlock(x, y, z, types == null ? uniform : types[i++]);" in build
      and "return out.build();" in build, "same builder calls")
check("IdentityHashMap<BlockState, BlockType> memo" in FAST and "if (state != last)" in FAST, "one lookup per distinct state")
check("hasOnlyAir" not in build, "no all-air shortcut (cave/void air go through VS's provider)")
check("verified < VERIFY_SECTIONS && !matchesOriginal(section, cache, air, types, uniform)" in build and "enabled = false;" in build,
      "self-check against the original; a difference turns it off")
check("catch (Throwable t) {\n            enabled = false;" in build, "any error: VS's own code")
typ = FAST.split("static BlockType typeOf(")[1].split("\n    }\n")[0]
check("pair == null ? null : pairSecond.invoke(pair)" in typ and "second instanceof BlockType t ? t : air" in typ, "?.second ?: air")
check('System.getProperty("radaraddon.vsDenseFast")' in FAST, "off switch")

check("static BlockType typeOfMemo(" in FAST and "if (typesFor != cache)" in FAST and "typeOfMemo(cache, palette.valueFor(id), air)" in FAST
      and "if (typeOf(cache, section.getBlockState(x, y, z), air) != (types == null ? uniform : types[i++])) return false;" in FAST,
      "state -> type remembered across sections (cleared with a new VS cache); the self-check still asks VS directly")
print(f"{'PASS' if FAIL == 0 else 'FAIL'} vs_dense_terrain {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
