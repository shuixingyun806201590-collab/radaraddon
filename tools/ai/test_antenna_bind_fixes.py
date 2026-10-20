"""Split-antenna binding (10-20): ANT bind auth, stale bindings after store/deploy, consoles driving dishes that
never registered them, ground auto-pick radius, directory broadcast / callsign scan cost, far getBlockEntity in
tryExclusive, silent fallback. Server-side only; packets/client untouched. Source contracts.
Run: python tools/ai/test_antenna_bind_fixes.py
"""
from pathlib import Path
import re
import sys

J = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


rd = lambda rel: (J / rel).read_text(encoding="utf-8")
ops = rd("radar/AntennaBindOps.java")
idx = rd("radar/AntennaIndex.java")
ant = rd("block/entity/RadarAntennaBlockEntity.java")
sr = rd("block/entity/SearchRadarBlockEntity.java")
bp = rd("blueprint/BlueprintBlockNbt.java")
chaff = rd("guidance/aam/ChaffDipole.java")


def body(src, sig):
    i = src.index(sig)
    j = src.index("{", i)
    d = 0
    for k in range(j, len(src)):
        d += src[k] == "{"
        d -= src[k] == "}"
        if d == 0:
            return src[j:k + 1]
    return src[j:]


# 1 authorization + IFF + EXCL
for m in ("public static Result apply(", "public static Result applyByCallsign(", "public static Result setCallsign("):
    b = body(ops, m)
    check("if (!operatesConsole(player, " in b and "return Result.DENY_IFF;" in b, f"1 {m} requires the sender to operate the console")
oc = body(ops, "public static boolean operatesConsole(")
check("menuPos(player)" in oc and "worldToShipyard(ship, mp)" in oc, "1 open menu matches console (world<->shipyard)")
check("ExistingBlockEntities.playerShip(player)" in oc and "if (sid == 0L) return false;" in oc, "1 same ship only; ground consoles need the menu")
iff = body(ops, "@Nullable ServerPlayer player, boolean remote) {")
check("if (a == b && a != 0L) return true;" in iff and "if (a == 0L && b == 0L && !remote) return true;" in iff, "1 same ship / near ground-ground only")
check("return ia != 0 && ib != 0 && ia == ib;" in iff and "ia == 0 || ib == 0" not in iff, "1 cross-ship needs equal non-zero IFF")
check("mode == Mode.EXCL && !exclAllowed(sl, console, dish, ant)" in ops and "return Result.BUSY;" in body(ops, "private static Result bindDish("), "1 EXCL gated, rejected as BUSY")
ex = body(ops, "private static boolean exclAllowed(")
check("if (b != 0L) return a == b;" in ex and "ant.dropStaleClaims();" in ex, "1 EXCL: same-ship dish or ground dish with empty/stale owner")
for f in ("network/AntennaBindPacket.java", "network/AntennaCallsignBindPacket.java", "network/AntennaDirectoryPacket.java"):
    s = rd(f)
    check("encode(" in s and "decode(" in s, f"1 {f} codec still present (unchanged packet)")

# 2a dish self-heal
check("public void dropStaleClaims()" in ant and "isLiveMinecraftLevel(level)" in body(ant, "public void dropStaleClaims()"), "2a self-heal exists, FakeLevel guarded")
st = body(ant, "private boolean staleClaim(")
check("getChunkNow(" in st and "return false;" in st, "2a unloaded console chunk keeps the claim")
check("ExistingBlockEntities.get(level, console)" in st and "worldPosition.equals(AntennaBindOps.boundOf(be))" in st, "2a drop when console there is not bound back")
check("hasBlockEntity()" in st, "2a block still there but BE not attached yet is not stale")
check(re.search(r"floorMod\(gt \+ worldPosition\.asLong\(\), 40L\) == 0L\) dropStaleClaims\(\);", ant) is not None, "2a runs every 40 ticks")
# 2b remap on paste
lb = body(bp, "Map<Long, Long> oldToNew, Map<Long, Object> centerPositions) {")
check("remapAntennaLinks(tag, newShip, oldShipId, oldCenter, rot);" in lb, "2b paste remaps antenna links")
rm = body(bp, "private static void remapAntennaLinks(")
for k in ('"ant_x"', '"ecs_antenna"', '"ExclX"', '"SoftUsers"', '"HasExcl"', '"ant_bound"'):
    check(k in rm, f"2b handles existing key {k}")
check("rot == Rotation.NONE" in rm and "getShipyardAABB(newShip)" in rm, "2b exact shift only for pure translation")

# 3 registration required
fa = body(idx, "public static RadarAntennaBlockEntity findAssignedOrAuto(")
check("registered(level, ant, radarPos)" in fa, "3 bound dish must list the console")
rg = body(idx, "private static boolean registered(")
check("ant.isOwner(console) || ant.isShareUser(console)" in rg and "instanceof ServerLevel" in rg, "3 server-side owner/share check")

# 4 ground auto-pick radius / exclusive
fr = body(idx, "public static RadarAntennaBlockEntity findForRadar(")
check("shipId != 0L ? 96.0 : MAX_BIND_BLOCKS" in fr, "4 ground auto-pick 48, same ship 96")
check("ant.isExclusive() && !ant.isOwner(radarPos)" in fr, "4 skip dishes exclusively owned by another console")

# 5 directory throttle + callsign lazy check
ss = body(sr, "private void syncStatus(")
check("syncDirectoryToViewers(" in ss and "AntennaBindOps.syncDirectory(" not in ss, "5 periodic directory only to menu viewers")
check("gt - dirBeatGt >= 40L" in ss, "5 40-tick heartbeat")
sv = body(ops, "public static int syncDirectoryToViewers(")
check("console.equals(menuPos(p))" in sv and "if (viewers.isEmpty()) return 0;" in sv, "5 no viewers: nothing built")
check("if (h == lastHash && !heartbeat) return h;" in sv and "sendToClient(p, pkt)" in sv and "sendToNearbyPlayers" not in sv, "5 hash gate, per-viewer send")
tk = body(ant, "public void tick() {")
check("callsignChecked" in tk and "100L) == 0L" in tk, "5 callsignTaken lazy (changed or every 100 ticks)")
check(tk.index("boolean due") < tk.index("AntennaIndex.callsignTaken"), "5 callsignTaken behind the due gate")

# 6 tryExclusive
te = body(ant, "public boolean tryExclusive(")
check("level.getBlockEntity(" not in te and "ExistingBlockEntities.get(level, p)" in te, "6 no far getBlockEntity")
check("instanceof MissileWarningBlockEntity e && worldPosition.equals(e.getBoundAntennaPos())" in te and "e.setAntennaBind(null, false);" in te, "6 kicked ECS cleared")
check("p.equals(s.getBoundAntennaPos())" not in te and "worldPosition.equals(s.getBoundAntennaPos())" in te, "6 kicked console compare uses the dish position")

# 7 fallback + chaff
check("if (searchConsole && fireControlOnly(level, ant, radarPos)) continue;" in fr, "7 search fallback skips FC-only dishes")
gh = body(chaff, "private static double ghzOfRadar(")
check("AntennaIndex.findForConsole(level, pos)" in gh and "getBoundAntennaPos" not in gh, "7 chaff reads the dish actually in use")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} antenna_bind_fixes {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
