"""Pilot anti-radiation seeker lock on the airborne HUD (10-21, War Thunder style).

Before: the only emitter picks were the pilot's K "mark source" (only while an enemy FCR locks you, chat
message only), the WSO TEWS list (WSO HUD only) and the PG map R# leg; a plain pilot ARM shot used the
radar-locked ship, never a chosen emitter, and the pilot HUD had no ARM symbology.
After: with an ARM pylon selected the HUD polls the server (ext channel 4) for the emitters inside the rack
seeker FOV (bearing + kind, no range); K locks the one nearest the boresight / cycles; the shot locks that emitter.
Source contracts only (needs a client + server).
Run: python tools/ai/test_arm_pilot_lock.py
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


lock = rd("guidance/ArmPilotLock.java")
state = rd("guidance/ArmPilotLockState.java")
hud = rd("network/ArmSeekerHudPacket.java")
act = rd("network/ArmSeekerActionPacket.java")
ext = rd("network/ExtNetwork.java")
client = rd("client/hmd/ArmSeekerClient.java")
fire = rd("network/AirborneRackFirePacket.java")
fcr = rd("network/FcrWeaponActionPacket.java")
seeker = rd("guidance/ArmSeeker.java")
keys = rd("client/screen/HeadTrackRenderer.java")
hooks = rd("client/ClientPacketHooks.java")
hmd = rd("client/hmd/AirborneHmdHud.java")
mod = rd("RadarAddonMod.java")

# 1. network: ext channel only, protocol bumped, directions set
check(int(ext.split('PROTOCOL = "')[1].split('"')[0]) >= 4, "ext channel protocol bumped to 4 (or later)")
check("ArmSeekerActionPacket.class" in ext and "PLAY_TO_SERVER" in ext.split("ArmSeekerActionPacket.class")[1][:300], "action packet C2S")
check("ArmSeekerHudPacket.class" in ext and "PLAY_TO_CLIENT" in ext.split("ArmSeekerHudPacket.class")[1][:300], "hud packet S2C")
check("ArmSeeker" not in rd("network/RadarAddonNetwork.java"), "main channel (256 cap) untouched")
check('if (n < 0 || n > MAX) throw' in hud, "decode bounds the emitter count")
check("buf.readFloat" in hud and "distance" not in hud.lower().split("*/")[-1], "bearing only, no range on the wire")
check('SafeClientDispatch.run("armSeekerHud", ArmSeekerHudPacket.class, pkt)' in hud and "public static void armSeekerHud(com.yourname.radaraddon.network.ArmSeekerHudPacket pkt)" in hooks,
      "dedicated-server-safe client dispatch")

# 2. server: guards, FOV, lock maintenance
poll = lock.split("public static void poll")[1].split("public static ArmPilotLockState lockFor")[0]
check("VS2ReflectionHelper.isLiveMinecraftLevel(sl)" in poll, "FakeLevel guard first")
check("NetworkGuards.requireNearBlock(player, radar)" in poll and "NetworkGuards.requireNearBlock(player, rack)" in poll, "player must be at the seat and rack")
check("LaserPodRackScan.isArmKind(LaserPodRackScan.kindOf(sl.getBlockState(rack)))" in poll, "rack must be an ARM rack")
check("RackVsLaunch.seekerBoresight" in poll and "RackVsLaunch.opticalOrigin" in poll, "FOV is the rack seeker boresight (same axis the missile gets)")
check("FOV_DEG = ArmSeeker.CUED_HALF_CONE_DEG" in lock and "RANGE = ArmSeeker.CUED_RANGE" in lock, "HUD FOV/range = cued seeker cone")
vis = lock.split("private static List<RadiatingEmitterEntry> visible")[1].split("private static int maintain")[0]
check("if (own != 0L && e.shipId() == own) continue;" in vis and "EmitterWatch.isRadiating(sl, e.pos())" in vis, "own ship and silent emitters never shown")
mt = lock.split("private static int maintain")[1].split("private static int autoSelect")[0]
check("st.memory > EmitterWatch.MEMORY_TICKS" in mt and "return MEMORY;" in mt, "emitter off -> memory, then dropped")
check("Math.cos(Math.toRadians(GIMBAL_DEG))" in mt, "outside the gimbal -> dropped")
check("st.lastDir = to.normalize();" in mt.split("if (radiating)")[1].split("st.memory += dt")[0], "direction only refreshed while radiating (frozen in memory)")
cy = lock.split("private static int autoSelect")[1]
check("seen.get(0)" in cy and "now - st.lastSwitch < 10L" in cy, "auto selects nearest boresight with 0.5s switch cooldown")
check("now - st.lastPoll > STALE_TICKS" in poll and "getGameTime() - st.lastPoll > STALE_TICKS" in lock, "stale HUD lock not used")
check("Long.MIN_VALUE / 4" in state, "initial poll tick cannot overflow the subtraction")

# 3. fire path
check("ArmPilotLock.lockFor(player, pkt.radarPos)" in fire, "rack fire reads the pilot lock")
fb = fire.split("Vec3 missionAim =")[1]
check(fb.index("} else if (missionAim != null)") < fb.index("} else if (isArm && armEmitter != null)") < fb.index("} else if (pendingShip != 0L)"),
      "PG mission leg still wins; pilot lock beats the radar-locked ship")
check("tagArmNearby(sl, rackPos, preferShip, emitter)" in fire, "bind with the locked emitter (and a next-tick retry)")
check("ArmSeeker.lockSpecific(sl, best, emitter)" in fcr, "missile locks exactly that emitter")
check("public static Entity tagArmNearby(ServerLevel sl, BlockPos rackPos, long preferShipId) {\n        return tagArmNearby(sl, rackPos, preferShipId, null);" in fcr,
      "other callers unchanged")
check("public static boolean lockSpecific" in seeker, "ArmSeeker exposes a specific lock")

# 4. client
check("ArmSeekerClient.lockKey(activeRadarPos)" in keys and "HudRadarScope.markArm(activeRadarPos);" in keys, "K = ARM lock when an ARM pylon is selected, else old mark")
check("ArmSeekerClient.tickAndDraw(g, font, mc, radarPos, feed, alpha, rej < REJ_2);" in hmd, "pilot HUD draws the seeker")
check("LaserPodRackScan.isArmKind(p.kind())" in client and "p.loaded()" in client, "only for a loaded ARM pylon")
check("POLL_EVERY = 5" in client, "poll at 4 Hz")

# 5. project constraints: top-level types, no enum-switch synthetic classes, preload
def code(src):
    return re.sub(r"//[^\n]*", "", re.sub(r"/\*.*?\*/", "", src, flags=re.S))


for name, src in (("ArmPilotLock", lock), ("ArmPilotLockState", state), ("ArmSeekerClient", client),
                  ("ArmSeekerHudPacket", hud), ("ArmSeekerActionPacket", act)):
    body = code(src)
    check(len(re.findall(r"\b(class|record|enum|interface)\s+\w+", body)) == 1, f"{name}: no nested types")
    check("switch" not in body, f"{name}: no switch (enum switch makes a $1 class)")
check('"com.yourname.radaraddon.guidance.ArmPilotLockState"' in mod, "state class preloaded")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} arm_pilot_lock {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
