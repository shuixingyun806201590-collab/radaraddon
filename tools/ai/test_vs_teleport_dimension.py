"""VS teleport dimension id (found 10-22 while checking "VS 传送是否只能固定朝向").

VS 2.3.0-beta.10 ShipObjectServerWorld.teleportShip: newDimension != ship.getChunkClaimDimension() -> cross-dimension
branch (moveTerrainAcrossDimensions, unload, re-claim). The claim dimension is a VS id built by MixinLevel.getDimensionId
as registryName + ":" + location = "minecraft:dimension:minecraft:overworld"; getResourceKey() splits it on ':' and reads
four parts. We passed "minecraft:overworld": every same-dimension teleport took the cross branch, the parser threw after
ShipObjectServer.teleportShip had already written the pose, and the wrapper returned false. CampaignBodies.bind then
teleported again with an identity quaternion: the hull ended at the right place with a fixed heading.
Source contracts + the id arithmetic (no game here). Run: python tools/ai/test_vs_teleport_dimension.py
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
OPS = (ROOT / "src/main/java/com/yourname/radaraddon/vs2/VS2ShipOps.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


api = OPS.split("private static boolean teleportViaWorldApi(ServerLevel level, Object ship, Vec3 worldPos, double yawRad,Object requestedRotation) {")[1].split("\n   }\n")[0]
check("String dim = vsDimensionId(level);" in api, "teleport data carries VS's own dimension id")
check("level.dimension().location().toString()" not in api, "not the vanilla resource location")
vid = OPS.split("static String vsDimensionId(ServerLevel level) {")[1].split("\n   }\n")[0]
check('ReflectCache.publicMethod(level.getClass(), "getDimensionId")' in vid, "DimensionIdProvider (VS MixinLevel)")
check("return null;" in vid, "unknown: null = stay in the ship's dimension (no cross branch)")


def vs_id(registry, location):
    return registry + ":" + location            # MixinLevel: "\u0001:\u0001"


def parse(dim):                                   # VSGameUtilsKt.getResourceKey: split(':'), parts 0..3
    p = dim.split(":")
    return (p[0] + ":" + p[1], p[2] + ":" + p[3])


claim = vs_id("minecraft:dimension", "minecraft:overworld")
check(claim == "minecraft:dimension:minecraft:overworld", "VS id shape")
check("minecraft:overworld" != claim, "old value never equalled the claim: cross-dimension branch every time (the bug)")
try:
    parse("minecraft:overworld")
    check(False, "old value should not parse")
except IndexError:
    check(True, "old value: VS's parser throws after the pose was written")
check(parse(claim) == ("minecraft:dimension", "minecraft:overworld"), "VS id parses")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} vs_teleport_dimension {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
