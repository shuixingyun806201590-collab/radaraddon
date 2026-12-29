"""Campaign static shell (user 10-22): "超视距距离就刷vs实体 只不过这个vs实体是弱的 ... 3500m以下1500m以上（1500以下会让ai脱离静态）
... 战损没必要 ... 武器出膛速度需要你额外写计算在发射时补上".

Between shell_near and shell_far a live campaign aircraft is a real TAOV hull, static, flown by the campaign mover and
teleported (full rotation + velocity) every shell_period ticks; no follow-the-aircraft world-chunk tickets; computed
velocity published for launch inertia / Doppler / lead. Inside shell_near: physics + TAOV (live_limit), else it waits
outside. Prototype: config "shell" default 0. Source contracts + geometry (no game here).
Run: python tools/ai/test_campaign_shell.py
"""
from pathlib import Path
import math
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SHELL = (J / "campaign/CampaignShell.java").read_text(encoding="utf-8")
BODIES = (J / "campaign/CampaignBodies.java").read_text(encoding="utf-8")
RUNTIME = (J / "campaign/CampaignRuntime.java").read_text(encoding="utf-8")
CFG = (J / "campaign/CampaignConfig.java").read_text(encoding="utf-8")
UNIT = (J / "campaign/CampaignUnit.java").read_text(encoding="utf-8")
STATE = (J / "campaign/CampaignShipState.java").read_text(encoding="utf-8")
DEBUG = (J / "campaign/CampaignDebug.java").read_text(encoding="utf-8")
FARKEEP = (J / "ai/AiFarKeep.java").read_text(encoding="utf-8")
KIN = (J / "vs2/KinematicShipVelocity.java").read_text(encoding="utf-8")
HELPER = (J / "vs2/VS2ReflectionHelper.java").read_text(encoding="utf-8")
OPS = (J / "vs2/VS2ShipOps.java").read_text(encoding="utf-8")
SAFETY = (J / "BreadMissileVsSafety.java").read_text(encoding="utf-8")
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


def ordered(src, *fragments):
    start = 0
    for fragment in fragments:
        pos = src.find(fragment, start)
        if pos < 0:
            return False
        start = pos + len(fragment)
    return True


# 1. config: off by default, user's band, validated
check('Map.entry("shell",0d),Map.entry("shell_far",3500d),Map.entry("shell_near",1500d)' in CFG, "default off, 1500..3500")
check("|engage_creative|shell|" in CFG and 'key.equals("shell")&&value>1' in CFG, "shell is a 0/1 switch")
check('key.equals("shell_near")&&value>=get("shell_far")' in CFG and 'key.equals("shell_far")&&value<=get("shell_near")' in CFG, "near < far")
check('if(get("shell_near")>=get("shell_far")){values.put("shell_near",1500d);values.put("shell_far",3500d);}' in CFG, "bad saves reset")
check('t.putBoolean("shell",shell)' in UNIT and 'u.shell=t.getBoolean("shell")' in UNIT, "saved: a restarted shell is still static")

# 2. ranges and budgets
check("Math.max(materialize, d.config.get(\"shell_far\"))" in SHELL and "on(d) && kind(k)" in SHELL, "shell kinds become real out to shell_far")
check('Math.max(virtualize, d.config.get("shell_far") + 600)' in SHELL, "virtualize past the band")
mobile = body(SHELL, "static int mobile(CampaignSavedData d, CampaignKind kind) {")
physics = body(SHELL, "static int physics(CampaignSavedData d) {")
has_slot = body(SHELL, "static boolean hasSlot(CampaignSavedData d,CampaignKind k){")
schedule = body(BODIES, "static void schedule(ServerLevel l,CampaignSavedData d,CampaignUnit retry,boolean mate){")
check('!u.shell && !u.representation.equals("VIRTUAL")' in mobile and "mobile(d,null)" in physics
      and "int live=CampaignShell.physics(d);" in schedule, "shells cost no physics slot")
check("gap<=(u.kind==CampaignKind.SHIP?220:CampaignShell.spawnRange(d,u.kind))" in schedule
      and "distance>CampaignShell.dropRange(d,u.kind)" in schedule, "aircraft use the shell ranges, ships use their own radius")
check('physics(d)<d.config.get("live_limit")' in has_slot
      and '(!CampaignRuntime.capped(k)||mobile(d,k)<CampaignRuntime.cap(d,k))' in has_slot,
      "both global and class seats are required")
check("transportOver" not in BODIES and "OVER_LIMIT" not in BODIES
      and ordered(schedule, "for(CampaignUnit u:candidates){", "if(!CampaignShell.hasSlot(d,u.kind))continue;",
                  "paceGate.admit(", "CampaignBudget.catchingUp()", "materialize(l,d,u,mate||formation!=0)"),
      "every new hull, including transports and formation mates, needs an assembly slot before static binding")
check("!AirRoute.taxi(u)||d.clock>=u.air.departure&&AirRoute.runwayFree(d,u)" in schedule
      and "!AirRoute.runwayMotion(x)" in schedule, "taxi departure gate and runway protection")
check("x.live()&&!x.shell&&" in BODIES and "x.live()&&!x.shell&&!x.task.equals(\"SUPPLY\")&&d.clock-x.lastHit" in BODIES, "a shell (or the stronghold transport) is never torn down to free a physics slot")
check("if(u.kind!=CampaignKind.SHIP&&!u.shell&&!CampaignFlightRuntime.guarded(l,u))lease(l,u);" in schedule,
      "no representation lease for a shell")
check('distance>d.config.get("shell_near")+400' in BODIES and "!com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l,hull)" in BODIES,
      "physics -> shell again only past shell_near+400, quiet, nobody aboard")
check("boolean wasShell=u.shell;" in BODIES and "virtualize(l,d,u)&&!wasShell)live--;" in BODIES, "physics count right after virtualize")

# 3. lifecycle
bind = body(BODIES, "private static boolean bind(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){")
check("if(AirRoute.runwayMotion(u)||CampaignShell.wants(l,d,u))CampaignShell.enter(l,d,u,ship);" in bind,
      "runway motion or spawn in the band enters a shell at once")
check("org.joml.Quaterniond pose=CampaignShell.hull(u);" in bind, "spawn pose = attitude x nose")
check("if(u.live()){if(u.shell)CampaignShell.tick(l,d,u);else CampaignBodies.update(l,d,u);" in RUNTIME, "shell flown by the campaign")
check("    static void move(ServerLevel l,CampaignSavedData d,CampaignUnit u){" in RUNTIME, "mover shared")
check("u.kind!=CampaignKind.SHIP&&!u.live()&&u.hostile!=null" in RUNTIME, "standoff ring is for virtual units only")
tick = body(SHELL, "static void tick(ServerLevel l, CampaignSavedData d, CampaignUnit u) {")
check("boolean slot = hasSlot(d,u.kind);" in tick
      and "if (slot && !AirRoute.runwayMotion(u) && (!on(d) || CampaignRuntime.near(l, u.pos) <= near)) { release(l, d, u, ship); return; }" in tick,
      "near or disabled shells still require a free slot and completed runway motion")
check("if (!slot && !AirRoute.runwayMotion(u)) holdOutside(l, u, near + 100);" in tick
      and "if (AirRoute.landing(u) || Math.floorMod(" in tick, "no slot: hold outside without displacing runway traffic")
check(tick.index("CampaignRuntime.move(l, d, u);") < tick.index("teleportKinematic(l, ship, u.pos, hull(u), u.vel)"), "move then teleport")
check(ordered(tick, "if (!u.alive())", "if (u.shipId > 0) teardown(l, d, u, id);",
              "else KinematicShipVelocity.remove(id); return;", "KinematicShipVelocity.put(id, u.vel);"),
      "retirement cleans a remaining hull or just its velocity, only survivors publish")
check("if (!VsPhysics.isStaticHeld(u.shipId)) VsPhysics.setStatic(ship, true);" in tick, "re-held after a restart")
enter = body(SHELL, "static void enter(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship) {")
check("VsPhysics.setStatic(ship, true)" in enter and "AmmoChunkLeases.release(l, u.id)" in enter and "AiFarKeep.release(l, u.shipId)" in enter,
      "static hold, leases and follow ticket dropped")
rel = body(SHELL, "static void release(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship) {")
check("VsPhysics.setStatic(ship, false);" in rel and rel.index("setStatic(ship, false)") < rel.index("teleportKinematic"), "unfreeze, then hand over velocity")
check("KinematicShipVelocity.remove(u.shipId);u.shell=false;" in BODIES.split("private static void revert(")[1][:400], "revert clears the shell")
check("if(hold||!u.shell)VsPhysics.setStatic(ship,hold);" in BODIES, "resume keeps shells static")
check('append(u.shell?"[壳]":"")' in DEBUG, "/campaign debug shows shells")

# 4. no world chunks for shells
pulse = body(FARKEEP, "public static void pulse(ServerLevel sl, long shipId, double x, double y, double z) {", "\n\t}\n")
check("CampaignShell.isShell(sl, shipId)) return;" in pulse, "follow ticket never added for a shell")
check("CampaignShell.isShell((ServerLevel) lvl, id)) return true;" in FARKEEP, "TAOV expire range kept, no ticket")
check("public static void release(ServerLevel sl, long shipId) {" in FARKEEP and "removeRegionTicket(TICKET, pos, RADIUS, pos, true)" in FARKEEP, "ticket removed")

# 5. velocity for launch inertia, Doppler, lead
vel = body(HELPER, "public static Vec3 getShipVelocity(Object ship) {")
check("KinematicShipVelocity.get(getShipId(ship))" in vel and vel.index("KinematicShipVelocity") < vel.index("m_getVelocity.invoke"), "computed velocity first")
check("KinematicShipVelocity.has(getShipId(ship))) return Vec3.ZERO;" in HELPER, "no spin")
check("shipVelMps = VS2ReflectionHelper.getPointWorldVelocity(ship, entity.position());" in SAFETY, "launch inertia reads it")
check("public final class KinematicShipVelocity" in KIN and "ConcurrentHashMap" in KIN, "thread-safe top-level registry")
kin = body(OPS, "public static boolean teleportKinematic(ServerLevel level, Object ship, Vec3 pos, org.joml.Quaterniondc rot, Vec3 vel) {")
check("vsDimensionId(level), null" in kin and "kinData = ctor;" in kin and "kinTeleport = tp;" in kin, "same-dimension, cached reflection")
check("new org.joml.Vector3d(v.x, v.y, v.z)" in kin, "velocity carried in the teleport")

# 6. nose offset: hull = attitude * nose, attitude = hull * nose^-1, learned in fixed-wing physics flight
check("u.rotation=CampaignShell.attitude(u,hullRot);" in BODIES and "CampaignShell.learnNose(u,hullRot);" in BODIES, "physics: learn, store attitude")
check("u.rotation=CampaignShell.attitude(u,VsPhysics.rotation(ship));" in STATE, "capture stores attitude")
check("Math.atan2(-v.x, v.z), Math.atan2(v.y, Math.hypot(v.x, v.z)), 0" in SHELL
      and "rotationYXZ(Math.atan2(-velocity.x,velocity.z),Math.atan2(velocity.y,Math.hypot(velocity.x,velocity.z)),0)" in RUNTIME,
      "same attitude convention as the mover")
check("u.kind == CampaignKind.FIGHTER || u.kind == CampaignKind.BOMBER" in SHELL and "NOSE_SPEED = 40" in SHELL, "fixed-wing, fast only")


def qmul(a, b):
    w1, x1, y1, z1 = a
    w2, x2, y2, z2 = b
    return (w1*w2 - x1*x2 - y1*y2 - z1*z2, w1*x2 + x1*w2 + y1*z2 - z1*y2,
            w1*y2 - x1*z2 + y1*w2 + z1*x2, w1*z2 + x1*y2 - y1*x2 + z1*w2)


def conj(q):
    return (q[0], -q[1], -q[2], -q[3])


def yaw(a):
    return (math.cos(a / 2), 0.0, math.sin(a / 2), 0.0)


nose = yaw(math.pi / 2)                     # blueprint built along +X
att = yaw(0.7)
hull = qmul(att, nose)
back = qmul(hull, conj(nose))
check(all(abs(p - q) < 1e-12 for p, q in zip(back, att)), "attitude(hull(a)) == a")
learned = qmul(conj(att), hull)
check(all(abs(p - q) < 1e-12 for p, q in zip(learned, nose)), "offset = heading^-1 * hull recovers the nose")

# 7. hold-outside geometry
def hold(unit, player, r):
    dx, dz = unit[0] - player[0], unit[2] - player[2]
    h = math.hypot(dx, dz)
    ox, oz = (1, 0) if h < 1 else (dx / h, dz / h)
    dy = unit[1] - player[1]
    flat = math.sqrt(max(0, r * r - dy * dy))
    return (player[0] + ox * flat, unit[1], player[2] + oz * flat)


p = hold((900, 400, 300), (0, 100, 0), 1600)
check(abs(math.dist(p, (0, 100, 0)) - 1600) < 1e-6, "held exactly on the circle, altitude kept")

# 8. logical BVR shot from a shell (user 10-22: "逻辑导弹吧 不依赖taov")
COMBAT = (J / "campaign/CampaignCombat.java").read_text(encoding="utf-8")
fire = body(SHELL, "static void fire(ServerLevel l, CampaignSavedData d, CampaignUnit u) {")
launch_air = body(SHELL, "static void launchAir(ServerLevel l,CampaignSavedData d,CampaignUnit u,long target,Vec3 aim) {")
check("fire(l, d, u);" in tick, "every shell tick may fire")
check('u.kind != CampaignKind.FIGHTER || !u.blueprint.contains("FOX3") || u.ammo <= 0' in fire, "FOX3 fighters with rounds left only")
check("CampaignBodies.permits(l, u.shipId, target)" in fire, "same fire permission as live campaign aircraft (track, task, pause)")
check("aim.distanceToSqr(u.pos) > far * far" in fire, "inside shell_far")
check(ordered(fire, "SensorIlluminateIndex.publish", "CampaignThreats.locked(crew", "launchAir(l,d,u,target,aim);")
      and "FleetLaunch.create(l, AAM)" in launch_air, "RWR lock shown before launch")
check(ordered(fire, "d.clock - since < LOCK_LEAD", "d.clock < u.restartAfter", "s.source == u.contact && !s.ended",
              "launchAir(l,d,u,target,aim);") and "u.restartAfter = d.clock + FIRE_GAP;" in launch_air,
      "lock lead, one in flight, gap")
check("arrow.setDeltaMovement(u.vel.scale(1 / 20.0).add(fwd.scale(.3)));" in launch_air, "launch speed = computed carrier flight + eject")
check(ordered(launch_air, 'putLong("CampaignSource", u.contact)', 'putLong("target_ship", target)',
              "CampaignCombat.adopt(l, arrow)", "CampaignCombat.seedTrack(l, arrow.getUUID(), aim, d.clock)"),
      "campaign adopts the shot with carrier identity, target and initial track")
check(ordered(launch_air, "if (!CampaignCombat.adopt(l, arrow))", "return;", "u.ammo = Math.max(0, u.ammo - 1);", "u.bvr++;"),
      "failed adoption returns before spending a round")
check("static final int AAM_ROUNDS = 2;" in SHELL and "u.bvr >= AAM_ROUNDS" in fire and "u.bvr++;" in launch_air, "two long-range rounds per aircraft")
check(fire.index("u.bvr >= AAM_ROUNDS") < fire.index("SensorIlluminateIndex.publish"), "no lock warning once both are gone")
check('t.putInt("bvr",bvr)' in UNIT and 'u.bvr=Math.max(0,t.getInt("bvr"))' in UNIT, "saved: a reload does not refill them")
check("AAM = com.yourname.radaraddon.fleet.FleetRound.R37M" in SHELL, "long-range active-radar round")
check("launcher.kind.mobile()&&FleetRound.of(e)!=null&&FleetRound.of(e).airToAir()" in COMBAT
      and "launcher.alive()&&d.clock-launcher.trackSeen<=80" in COMBAT and "pitbullSees(l,s.pos,s.body,60,AAM_SEEKER,s.target,e)" in COMBAT,
      "midcourse on the aircraft's track, then own seeker")
sam = body((J / "campaign/CampaignSamRadar.java").read_text(encoding="utf-8"),
           "static boolean sam(CampaignShot s, CampaignUnit launcher) {")
check("launcher.kind == CampaignKind.TOR || CampaignPacCycle.launcher(launcher.kind)" in sam
      and "CampaignKind.FIGHTER" not in sam and "CampaignShell.AAM" not in sam
      and ordered(COMBAT, "boolean sam=CampaignSamRadar.sam(s,launcher);", "else if(sam){",
                  "CampaignSamRadar.guide(", "else if(s.target!=0&&s.source!=0){", "launcher.kind.mobile()"),
      "air-launched rounds follow a separate guidance branch from node radar")
check("LOCK_SINCE.remove(u.id);" in body(SHELL, "static void release(ServerLevel l, CampaignSavedData d, CampaignUnit u, Object ship) {"), "lock timer reset at hand-over")
carrier, fwd = (70.0, 0.0, 0.0), (1.0, 0.0, 0.0)
launch = tuple(c / 20 + f * .3 for c, f in zip(carrier, fwd))
check(abs(launch[0] - 3.8) < 1e-9, "70 b/s carrier -> 3.5 b/t inherited + 0.3 eject")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_shell {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
