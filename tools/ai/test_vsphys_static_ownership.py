"""/vsphys review (user 10-21: "vsphy指令也有几个优化 你看看写的有没有问题"): the always-on paths.

- Every server stop (PhysScoreRunner.clear -> unfreezeAll) and every world load (ServerEvents) cleared the static flag and
  zeroed the velocity of every ship in every dimension. VS saves isStatic with the ship, so a station a player set
  static came back dynamic after each restart. Control wake and the QoS sweep cleared it again whenever a player was
  near or a ControlCraft thruster ran. QoS now only undoes static flags it set itself (OWN_STATIC).
- The QoS sweep was gated twice (server tickCount % 10 and gameTime % 20): it ran on ~1 in 10 boots.
- QoS judged every dimension's ships against each level's players.
- History ring (~660 KB) pretty-printed on the server thread every 5 min, non-atomic.
- Force ledger: identityHashCode keys, never removed (strong refs to every ship), collisions.
- Torque (N·m) compared with the per-mass force cap: zeroed big ships' turning torque.
- Telemetry counted every ship's first sample as "moved": every parked ship became a HIGH stall.
Source contracts + gate arithmetic (no game here). Run: python tools/ai/test_vsphys_static_ownership.py
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
QOS = (J / "vs2/ShipQosManager.java").read_text(encoding="utf-8")
VSP = (J / "vs2/VsPhysics.java").read_text(encoding="utf-8")
CMD = (J / "vs2/PhysicsDiagCommands.java").read_text(encoding="utf-8")
SCORE = (J / "vs2/PhysScoreRunner.java").read_text(encoding="utf-8")
EVT = (J / "ServerEvents.java").read_text(encoding="utf-8")
HIST = (J / "vs2/PhysicsHistoryLog.java").read_text(encoding="utf-8")
LEDGER = (J / "vs2/ShipForceLedger.java").read_text(encoding="utf-8")
GTF = (J / "mixin/vs/MixinGameTickForceApplier.java").read_text(encoding="utf-8")
WRAP = (J / "mixin/controlcraft/MixinPhysShipWrapperForceScale.java").read_text(encoding="utf-8")
TEL = (J / "vs2/PhysicsTelemetry.java").read_text(encoding="utf-8")
HELP = (J / "vs2/VS2ReflectionHelper.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, head, end="\n    }\n"):
    return src.split(head)[1].split(end)[0]


# 1. only our own static flags are ever cleared
clear_own = body(QOS, "private static boolean clearOwnStatic(Object ship, long shipId) {")
check("if (!OWN_STATIC.contains(shipId)) return false;" in clear_own, "clearOwnStatic: ours only")
check("VsPhysics.isStaticHeld(shipId)" in clear_own and "OWN_STATIC.remove(shipId);\n            return false;" in clear_own,
      "a hold took the ship over: its owner decides")
check(QOS.count("trySetStatic(ship, false)") == 2, "static cleared only in clearOwnStatic and the admin hold release")
mark = body(QOS, "private static boolean markFrozen(Object ship, long id, FreezeReason reason) {")
check("!OWN_STATIC.contains(id) && VsPhysics.isStaticNow(ship)" in mark
      and "if (wasStatic && reason != FreezeReason.INVALID) return false;" in mark, "already-static ship is not ours to freeze")
check("if (staticOk) OWN_STATIC.add(id);" in mark, "ownership recorded only when we set it")
unf = body(QOS, "public static boolean unfreezeShip(ServerLevel level, long shipId) {")
check("return clearOwnStatic(ship, shipId);" in unf and "setShipVelocityQuiet" not in unf, "unfreeze: no blanket velocity zero")
wake = body(QOS, "public static boolean ensureAwakeForControl(long shipId) {", "\n    }\n}")
check(wake.index("if (!frozen && !OWN_STATIC.contains(shipId)) return !shouldBlockForces(shipId);")
      < wake.index("PENDING_CONTROL_WAKES.add"), "thrust on someone else's static ship wakes nothing")
check("clearOwnStatic(ship, shipId);" in wake, "residual clear limited to ours")
all_ = body(QOS, "public static int unfreezeAll(ServerLevel level) {")
check("getAllShips" not in all_ and "VsPhysics.releaseAllStaticHoldIds()" in all_, "unfreeze all: ours + holds, not every ship")
check("static List<Long> releaseAllStaticHoldIds()" in VSP and "static boolean isStaticNow(" in VSP, "VsPhysics helpers")

# 2. stop / load
stop = body(CMD, "public static void onStop(ServerStoppingEvent event) {")
check(stop.index("ShipQosManager.releaseOwnFreezes(event.getServer())") < stop.index("VsPhysics.releaseAllStaticHolds()"),
      "stop: our freezes handed back before holds are forgotten")
rel = body(QOS, "public static int releaseOwnFreezes(net.minecraft.server.MinecraftServer server) {")
check("clearOwnStatic(ship, id)" in rel and "OWN_STATIC.clear();" in rel and "FROZEN.clear();" in rel, "release + forget session")
clr = body(SCORE, "public static synchronized void clear(ServerLevel level) {")
check("boolean active = settingsSaved || phase != Phase.IDLE;" in clr
      and "if (active && level != null) ShipQosManager.unfreezeAll(level);" in clr, "no score run, nothing to undo at stop")
load = body(EVT, "public static void onWorldLoad(LevelEvent.Load event) {")
check("unfreezeAll" not in load, "world load leaves ships alone")

# 3. sweep cadence + dimensions
tick = body(QOS, "public static void serverTick(ServerLevel level) {")
check("getGameTime() % CHECK_INTERVAL" not in tick, "single gate")
check("if (tc % ShipQosManager.CHECK_INTERVAL == 0) {" in CMD, "caller gates on the server tick counter")


def runs(offset, old=True):
    """does the sweep body ever run in a session whose gameTime = tickCount + offset"""
    for tc in range(0, 200):
        gt = tc + offset
        if old and tc % 10 == 0 and gt % 20 == 0:
            return True
        if not old and tc % 20 == 0:
            return True
    return False


old_rate = sum(runs(o) for o in range(100)) / 100
check(abs(old_rate - 0.1) < 1e-9, f"old double gate ran on {old_rate:.0%} of boots (the bug)")
check(all(runs(o, old=False) for o in range(100)), "new gate runs every boot")
check("private static List<Object> shipsOf(ServerLevel level)" in QOS and "isShipInDimension(ship, level)" in QOS,
      "ships judged in their own dimension")
check("VS2ReflectionHelper.getAllShips(level)" not in QOS.replace(
    "List<Object> all = VS2ReflectionHelper.getAllShips(level);", "").replace(
    "for (Object any : VS2ReflectionHelper.getAllShips(level)) {", ""), "every QoS loop filtered")
check(tick.index("for (Object any : VS2ReflectionHelper.getAllShips(level))") < tick.index("for (Object ship : shipsOf(level))"),
      "pruning still sees every dimension")
dimh = body(HELP, "public static boolean isShipInDimension(Object ship, Level level) {")
check('"getChunkClaimDimension"' in dimh and '"getDimensionId"' in dimh and "return d.equals(w);" in dimh, "VS id strings")
check(dimh.count("return true;") >= 2, "unknown keeps old behaviour")

# 4. history save off the server thread, atomic
check(len(re.findall(r"\bsaveQuiet\(\);", HIST)) == 1, "sync save only for export (and server stop, outside)")
check(HIST.count("saveAsync();") == 3, "periodic + incident saves async")
w = body(HIST, "private static void writeRing(PersistData data) {")
check("phys_history_ring.json.tmp" in w and "ATOMIC_MOVE" in w and "synchronized (WRITE_LOCK)" in w, "tmp + move, one writer")
check("catch (Exception ignored) {}" not in w and "LOGGER.warn" in w, "failure logged (throttled), not swallowed")
check("t.setDaemon(true);" in HIST, "writer never blocks shutdown")

# 5. ledger, torque, telemetry
check("identityHashCode" not in LEDGER.split("*/", 2)[-1] and "new MapMaker().weakKeys().makeMap()" in LEDGER
      and "new MapMaker().weakKeys().weakValues().makeMap()" in LEDGER, "weak identity maps")
check("reject(torque, true)" in GTF and "double mass = torque ? 0.0 :" in GTF, "GTF: torque skips the per-mass cap")
check("scale(torque, true)" in WRAP and "isRunawayForce(mag, torque ? 0.0 : mass)" in WRAP, "CC wrapper: same")
check("SessionCrashProbe.ON && (invalid || mag >= 1.0e6)" in WRAP, "no debug JSON built on the physics thread when off")
check("double moved = t.lastPos == null ? 0 : t.lastPos.distanceTo(pos);" in TEL, "first sample judged by velocity")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} vsphys_static_ownership {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
