"""ARM pilot source contracts. Run with python tools/ai/test_arm_pilot_lock.py.

Rack polls carry bearings, not range. A manual mission keeps priority, then a matching
pilot cue, then autonomous search. The server follows confirmed launches after the
pylon is empty. See shore29/missiles for executable clock and wire checks.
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


def code(src):
    return re.sub(r"//[^\n]*", "", re.sub(r"/\*.*?\*/", "", src, flags=re.S))


def rd(rel):
    return code((J / rel).read_text(encoding="utf-8"))


def section(source, signature):
    """Restrict a check to its own method or branch. Missing sections fail without aborting other checks."""
    start = source.find(signature)
    if start < 0:
        return ""
    brace = source.find("{", start + len(signature))
    if brace < 0:
        return ""
    depth = 0
    for i in range(brace, len(source)):
        if source[i] == "{":
            depth += 1
        elif source[i] == "}":
            depth -= 1
            if not depth:
                return source[brace + 1:i]
    return ""


def ordered(source, *parts):
    text = " ".join(source.split())
    cursor = 0
    for part in parts:
        at = text.find(part, cursor)
        if at < 0:
            return False
        cursor = at + len(part)
    return True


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
watch = rd("guidance/EmitterWatch.java")
link = rd("guidance/ArmFlightHud.java")
bearings = rd("guidance/ArmBearing.java")
receipt = rd("airborne/PendingPgBind.java")
rounds = rd("fleet/FleetRound.java")

# 1. network: ext channel only, protocol bumped, directions set
version = re.search(r'PROTOCOL\s*=\s*"(\d+)"', ext)
check(version and int(version[1]) >= 17 and ext.count("PROTOCOL::equals") >= 2, "ext 17+ required at both ends")
check("ArmSeekerActionPacket.class" in ext and "PLAY_TO_SERVER" in ext.split("ArmSeekerActionPacket.class")[1][:300], "action packet C2S")
check("ArmSeekerHudPacket.class" in ext and "PLAY_TO_CLIENT" in ext.split("ArmSeekerHudPacket.class")[1][:300], "hud packet S2C")
check("ArmSeeker" not in rd("network/RadarAddonNetwork.java"), "main channel (256 cap) untouched")
check('if (n < 0 || n > MAX) throw' in hud, "decode bounds the emitter count")
encode = section(hud, "public static void encode(")
decode = section(hud, "public static ArmSeekerHudPacket decode(")
check("buf.readFloat" in decode and not re.search(r"distance|range|shipId|targetId|lastPoint", hud, re.I),
      "bearing only, no distance or target identity on the wire")
check(re.findall(r"buf\.writeBlockPos\(([^)]+)\)", encode) == ["p.rack", "p.seat"]
      and encode.count("buf.writeFloat(") == 9 and "writeDouble" not in encode and "writeLong" not in encode,
      "the only coordinates sent identify our own rack and seat")
check(ordered(encode, "buf.writeBlockPos(p.seat)", "buf.writeVarInt(p.flight)", "buf.writeVarInt(p.remaining)",
              "buf.writeByte(p.flags)") and ordered(decode, "buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readUnsignedByte()")
      and "flight < 0" in hud and "remaining < 0 || remaining > 600" in hud and "(flags & ~31) != 0" in hud,
      "bounded flight handle, timer and status accompany the bearing")
check("ctx.get().getSender()" in act and "ArmPilotLock.poll(sender, pkt.radar, pkt.rack, pkt.action == LOCK)" in act,
      "server uses authenticated sender for rack poll and deliberate switch")
check('SafeClientDispatch.run("armSeekerHud", ArmSeekerHudPacket.class, pkt)' in hud and "public static void armSeekerHud(com.yourname.radaraddon.network.ArmSeekerHudPacket pkt)" in hooks,
      "dedicated-server-safe client dispatch")

# 2. server: guards, FOV, lock maintenance
poll = section(lock, "public static void poll(")
check(ordered(poll, "if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;", "NetworkGuards.requireNearBlock",
              "sl.isLoaded(rack)", "sl.getBlockState(rack)"), "live level and loaded chunk before state access")
check("if (!NetworkGuards.requireNearBlock(player, radar) || !NetworkGuards.requireNearBlock(player, rack)) return;" in poll,
      "player must be at the seat and rack")
check(ordered(poll, "byte rackKind = LaserPodRackScan.kindOf(sl.getBlockState(rack));",
              "if (!LaserPodRackScan.isArmKind(rackKind)) return;", "STATES.computeIfAbsent"),
      "reject non-ARM racks before creating pilot state")
check("RackVsLaunch.seekerBoresight" in poll and "RackVsLaunch.opticalOrigin" in poll, "FOV is the rack seeker boresight (same axis the missile gets)")
check("FOV_DEG = ArmSeeker.CUED_HALF_CONE_DEG" in lock and "RANGE = ArmSeeker.CUED_RANGE" in lock, "HUD FOV/range = cued seeker cone")
vis = section(lock, "private static List<RadiatingEmitterEntry> visible(")
check("if (own != 0L && e.shipId() == own) continue;" in vis
      and "if (!EmitterWatch.known(sl, e.pos()) || !EmitterWatch.isRadiating(sl, e.pos())) continue;" in vis,
      "own ship, silent and unknown emitters are never fresh detections")
check(ordered(vis, "d2 > RANGE * RANGE", "to.normalize().dot(axis) < cosMin", "out.add(e)",
              "out.sort(Comparator.comparingDouble(e -> -", ".normalize().dot(axis)"), "select by boresight within range and cone")
mt = section(lock, "private static int maintain(")
check("st.limit = rackKind == 15 ? EmitterWatch.MEMORY_TICKS : EmitterWatch.MODERN_MEMORY_TICKS;" in poll
      and "MEMORY_TICKS = 100;" in watch and "MODERN_MEMORY_TICKS = 400;" in watch,
      "rack family selects the early or late timer")
check("COMMIT_RANGE = 25.0;" in seeker and "MODERN_COMMIT_RANGE = 72.0;" in seeker
      and "return round != null && round.antiRadiation();" in section(seeker, "public static boolean modern(")
      and "return this==LD10||this==KH58||this==KH31P;" in section(rounds, "public boolean antiRadiation("),
      "only the three modern rounds receive extended memory and terminal commitment")
check(ordered(mt, "now - st.seenAt", "st.memory > st.limit", "clear(st);", "return NONE;", "return MEMORY;"),
      "shutdown keeps only the measured fix until the model-specific deadline")
check(mt.count("Math.cos(Math.toRadians(GIMBAL_DEG))") == 2, "both live and remembered locks respect the gimbal")
on = section(mt, "if (radiating)")
check("EmitterWatch.receiving(sl, st.emitter)" in mt and "st.lastDir = to.normalize();" in on
      and "st.lastPoint = point;" in on and "st.seenAt = now;" in on
      and not re.search(r"st\.(lastDir|lastPoint|seenAt)\s*=(?!=)|worldPos\(", mt.replace(on, "")),
      "direction and position refreshed only while radiating")
check("if (st.memory > 0) st.relockedUntil = now + 30;" in on and "st.memory = 0;" in on,
      "live measurement after silence reports a re-lock")
cy = section(lock, "private static int autoSelect(")
check("seen.get(0)" in cy and "now - st.lastSwitch < 10L" in cy and "st.lastSwitch = now;" in cy,
      "auto selects nearest boresight with 0.5s switch cooldown")
check("if (state != MEMORY || lockPress) state = autoSelect(" in poll, "no automatic replacement of a remembered cue")
check("now - st.lastPoll > STALE_TICKS" in poll and "getGameTime() - st.lastPoll > STALE_TICKS" in section(lock, "public static ArmPilotLockState lockFor("),
      "stale HUD lock not used")
check(ordered(poll, "mark.observed > 12", "EmitterWatch.known(sl, row.getKey()) && !EmitterWatch.isRadiating(sl, row.getKey())",
              "mark.silentUntil = now + ArmSeekerHudPacket.OFF_TICKS;", "flags |= ArmSeekerHudPacket.ALERT;")
      and "OFF_TICKS = 160;" in hud and "now >= mark.silentUntil || EmitterWatch.receiving(sl, row.getKey())" in poll
      and "ArmSeekerHudPacket.OFF_KIND" in poll, "only confirmed shutdown produces an eight-second mark, cleared on reactivation")
check("Long.MIN_VALUE / 4" in state, "initial poll tick cannot overflow the subtraction")

# 3. fire path
check("ArmPilotLock.lockFor(player, pkt.radarPos)" in fire, "rack fire reads the pilot lock")
release = section(lock, "public static void released(")
check(ordered(fire, "plannedLegForRack(pkt.rackPos)", "if (planned != null)", "pendingAim = planned.aim;",
              "pendingShip = planned.shipId;", "PendingPgBind.begin(pendingAim, pendingShip,",
              "PendingPgBind.end();", "Entity spawned =", "PendingPgBind.spawned();", "if (!ok)", "return;",
              "Vec3 missionAim =", "consumeManualFire(", "if (isArm)", "ArmPilotLock.released(player, pkt.radarPos, pkt.rackPos,",
              "spawned, armLock, targetId, missionAim == null && planned == null);"),
      "PG leg wins and the successful transaction supplies the exact projectile")
check(ordered(section(receipt, "public static void begin(@Nullable Vec3 gpsAim, long sid, long shot, @Nullable"),
              "spawned = null;", "active = true;") and ordered(section(receipt, "public static void onSpawned("),
              "if (!active || e == null) return;", "spawned = e;")
      and "shot == null" in release and "shot.level() != pilot.level()" in release and "shot.isRemoved()" in release
      and "!shot.isAddedToWorld()" in release and "!com.yourname.radaraddon.AntiRadiationHelper.isArmCapable(shot)" in release
      and "tagArmNearby" not in release and "TickTask" not in release,
      "a missing or invalid receipt cannot bind a nearby unrelated missile, even on a later tick")
check(ordered(release, "if (assign)", "rack.equals(cue.rack)", "cue.lastPoint != null", "cue.emitter != null",
              "age >= 0 && age <= EmitterWatch.memoryLimit(shot)", "bound = ArmSeeker.lockMeasured(level, shot, cue.emitter, cue.ship, cue.lastPoint,",
              "if (!bound)", "ArmSeeker.NBT_PREFER_SHIP, preferredShip", "ArmSeeker.tryAutonomousAcquire(shot)"),
      "fresh same-rack measured lock, including memory, wins over ship preference and fallback search")
check(ordered(section(seeker, "public static boolean lockMeasured("), "memoryTicks > EmitterWatch.memoryLimit(missile)",
              "bindEmitter(level, missile, emitter, shipId)", "measuredAim(level, missile, point)",
              "putBoolean(NBT_FROZEN, memoryTicks > 0)", 'putInt("radaraddon_arm_memory", memoryTicks)'),
      "handoff retains the observed emitter and memory age, not the hidden ship position")
check("ArmFlightHud.track(pilot, radar, rack, shot," in release and "if (irSpawned != null && irSpawned == munition)" in fcr,
      "HUD link requires a receipt on airborne and legacy FCR firing paths")
check("ArmSeeker.lockSpecific(sl, best, emitter)" in fcr, "missile locks exactly that emitter")
check("public static Entity tagArmNearby(ServerLevel sl, BlockPos rackPos, long preferShipId) {\n        return tagArmNearby(sl, rackPos, preferShipId, null);" in fcr,
      "other callers unchanged")
check("public static boolean lockSpecific" in seeker, "ArmSeeker exposes a specific lock")

# 4. client
check(ordered(keys, "if (!com.yourname.radaraddon.client.hmd.ArmSeekerClient.lockKey(activeRadarPos)) {",
              "HudRadarScope.markArm(activeRadarPos);"), "K = ARM lock with an ARM pylon, otherwise original mark")
check("ArmSeekerClient.tickAndDraw(g, font, mc, radarPos, feed, alpha, rej < REJ_2 && !photo);" in hmd,
      "pilot HUD draws the seeker, respecting photo and declutter modes")
pylon = section(client, "private static AirbornePylonSnap armPylon(")
draw = section(client, "public static void tickAndDraw(")
check("!LaserPodRackScan.isArmKind(p.kind())" in pylon and "!p.loaded()" in pylon
      and ordered(draw, "p = armPylon(seat)", "if (p != null && (gt - lastPollTick >= POLL_EVERY", "ArmSeekerActionPacket.POLL"),
      "only a selected loaded ARM rack is polled")
check("POLL_EVERY = 5" in client and "pilot.tickCount % 5 != 0" in link, "rack polls and flight telemetry at 4 Hz")
check(ordered(draw, "if (p == null && !flying) return;", "status(f, gt - received[i])", "if (p == null) return;", "drawHudRing")
      and "if (p == null) return" not in draw.partition("status(f, gt - received[i])")[0],
      "flight readout survives a rack switch or empty pylon, the unloaded reticle does not")
check("seat.equals(flights[i].seat)" in draw and "gt - received[i] > FRESH_TICKS" in draw
      and "ArmSeekerHudPacket.ENDED" in client and "ClientPlayerNetworkEvent.LoggingOut" in client
      and "Arrays.fill(flights, null)" in client, "expire stale, ended and disconnected client tracks")
check("CampaignCombat.resolve(level, row.getKey())" in link and "NetworkGuards.requireNearBlock(pilot, hud.seat)" in link
      and "links.size() >= ArmSeekerHudPacket.MAX_FLIGHTS" in link and "PlayerLoggedOutEvent" in link
      and "PlayerChangedDimensionEvent" in link and "LINKS.clear()" in link and "ArmPilotLock.clearAll()" in link,
      "bounded seat-scoped tracking through campaign transfer, dimension changes and logout")
check(ordered(link, "state == 1", "if (previous == 2) relockedUntil", "ArmSeekerHudPacket.RELOCK", "state == 2",
              "EmitterWatch.known(level, source) && !EmitterWatch.isRadiating(level, source)", "previous == 1",
              "ArmSeekerHudPacket.ALERT", "ArmSeekerHudPacket.SILENT", "EmitterWatch.memoryLimit(shot) - age"),
      "flight alerts and recovery are driven by confirmed server state transitions")
check('"RE-LOCK"' in client and '"MEM "' in client and "s.remaining - elapsed" in client
      and 'diamond(' in draw and 'ArmSeekerHudPacket.OFF_KIND' in draw and 'ArmSeekerHudPacket.SILENT' in draw
      and '"OFF"' in draw and "(gt / 5) % 2" in draw, "flashing hollow off marks, memory countdown and re-lock")
check(ordered(client, "pkt.flags & ArmSeekerHudPacket.ALERT", "now - lastAlert >= 8", "forUI(tone, 1.40f,",
              "playDelayed(", "forUI(tone, 0.78f,"), "rate-limited descending shutdown chirp")

# 5. project constraints: top-level types, no enum-switch synthetic classes, preload
for name, src in (("ArmPilotLock", lock), ("ArmPilotLockState", state), ("ArmSeekerClient", client),
                  ("ArmSeekerHudPacket", hud), ("ArmSeekerActionPacket", act),
                  ("ArmFlightHud", link), ("ArmBearing", bearings)):
    body = code(src)
    check(len(re.findall(r"\b(class|record|enum|interface)\s+\w+", body)) == 1, f"{name}: no nested types")
    check("switch" not in body, f"{name}: no switch (enum switch makes a $1 class)")
check('"com.yourname.radaraddon.guidance.ArmPilotLockState"' in mod, "state class preloaded")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} arm_pilot_lock {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
