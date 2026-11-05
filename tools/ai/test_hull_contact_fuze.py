"""Contact fuze vs VS ships (user 10-21: "KH38和巡航导弹会" - they reached the ship and flew through it).

Faults: (1) the arrow hit test clips prev->next against each ship at its current pose; a hull that moved into the path
this tick is missed, and KH-38 / pod-bound rounds carry no target_ship so the radar sweep never ran; (2) fleet onHit
never calls super, so a hit the warhead refused (unarmed / drop fuse) left the round at full speed inside the hull;
(3) any entity inside the target AABB started the 12-tick AABB noclip, which then ended on a single-point voxel test.
Source contracts plus the ship-relative segment arithmetic (no game here). Run: python tools/ai/test_hull_contact_fuze.py
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
FUZE = (J / "munition/HullContactFuze.java").read_text(encoding="utf-8")
BASE = (J / "bread/entity/CruisemissiletansheEntity.java").read_text(encoding="utf-8")
FLEET = (J / "fleet/FleetCruisemissileEntity.java").read_text(encoding="utf-8")
MGS = (J / "MissileGuidanceSystem.java").read_text(encoding="utf-8")
SAFE = (J / "BreadMissileVsSafety.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


# 1. the fuze
sweep = FUZE.split("public static BlockHitResult sweep(AbstractArrow missile) {")[1].split("\n    }\n")[0]
check("BreadMissileVsSafety.isArmed(missile)" in sweep, "only an armed round")
check("missile.level() instanceof ServerLevel" in sweep and "VsPhysics.isLiveLevel(level)" in sweep, "server, live level only (FakeLevel)")
check("id == launch" in sweep, "never the launch ship")
check("VsPhysics.pointVelocity(ship, cur).scale(1.0 / 20.0)" in sweep, "ship motion per tick (m/s -> blocks/tick, with spin)")
check("Vec3 from = prev.add(step);" in sweep and "Vec3 to = next.subtract(step);" in sweep, "path in the ship's frame + one tick ahead")
check("WorldShipRayClip.clipShip(level, id, from, to)" in sweep, "real voxels, not the empty AABB")
check("prev = cur;" in sweep, "a teleport is not a path")
check("best.toBlockHit()" in sweep, "nearest contact as a block hit (shipyard block, world location)")

# 2. wired into both cruise families, through the round's own onHitBlock
tick = BASE.split("public void tick() {")[1].split("\n\t}\n")[0]
check(tick.index("super.tick();") < tick.index("HullContactFuze.sweep(this)") < tick.index("BombFallAudio"),
      "after the arrow moved, before the trail")
check("!this.level().isClientSide() && !this.inGround" in tick and "this.onHitBlock(hull);" in tick,
      "server side, through onHitBlock (launch/decoy/arming guards stay)")
check("class FleetCruisemissileEntity extends CruisemissiletansheEntity" in FLEET and "super.tick();" in FLEET,
      "fleet rounds (KH-38, ONIKS, Harpoon...) inherit it")

# 3. a refused hit stops the fleet round
for kind in ("onHitEntity", "onHitBlock"):
    body = FLEET.split(f"public void {kind}(")[1].split("\n")[0]
    check("{burst(h.getLocation());stopDud(h.getLocation());}" in body or "burst(at);stopDud(at);}" in body,
          f"{kind}: dud stop after burst (entity hits use the round's own position, test_pod_gps_frame)")
dud = FLEET.split("private void stopDud(Vec3 hit){")[1].split("\n    }\n")[0]
check("isRemoved()" in dud and "MunitionRuntime.managed(this)" in dud and "isOwnShipBlast(this,hit)" in dud,
      "not after a real burst, not a runtime-owned impact, not on the own hull")
check('"dud_stop"' in dud and "notifyDestroyed" in dud and "discard();" in dud, "logged, chase camera told, removed")
check("round()==FleetRound.VIKHR){NavalWarhead.explode" in FLEET, "warhead routing unchanged")

# 4. AABB pass
AIM = (J / "vs2/ShipAimContact.java").read_text(encoding="utf-8")
empty = AIM.split("public static boolean isEmptyTargetAabbHit(")[1].split("\n    }\n")[0]
check("if (!com.yourname.radaraddon.BreadMissileVsSafety.isVsCollider(entityHit.getEntity())) return false;" in empty,
      "entity on deck is a real hit (MGS and ordinance both use this)")
aabb = MGS.split("private static boolean shouldIgnoreVlsAabbHit(Entity missile, HitResult hit) {")[1].split("\n    }\n")[0]
check(aabb.index("isEmptyTargetAabbHit") < aabb.index("beginAabbPass"), "checked before the pass starts")
tln = SAFE.split("public static void tickLaunchNoclip(ServerLevel level) {")[1].split("\n\t}\n")[0]
check("ShipAimContact.sweep(level, ent, sid)" in tln, "pass ends on a swept hull test")
check("contact.worldLocation().subtract(v.normalize().scale(0.5))" in tln and tln.index("ent.setPos(") < tln.index("clearAabbPass(ent);"),
      "backs up before the hull, then normal physics")


# 5. the other weapons (user 10-21: "你看看其他武器有没有类似情况")
MIX = (J / "mixin/MixinAbstractArrowMunitionLife.java").read_text(encoding="utf-8")
SPIKE = (J / "fleet/SpikeTvguidedEntity.java").read_text(encoding="utf-8")
AGM1 = (J / "bread/entity/Agm1tansheEntity.java").read_text(encoding="utf-8")
hook = MIX.split("private void radar$hullContactFuze(CallbackInfo ci) {")
check(len(hook) == 2 and '@Inject(method = {"tick", "m_8119_"}, at = @At("RETURN"), remap = false, require = 0)' in hook[0][-200:]
      and "HullContactFuze.afterArrowTick((AbstractArrow) (Object) this);" in hook[1][:200], "every arrow tick RETURN")
after = FUZE.split("public static void afterArrowTick(AbstractArrow arrow) {")[1].split("\n    }\n")[0]
check("instanceof com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity" in after, "cruise family keeps its direct hook")
check("isRadaraddonEntity(arrow)" in after and "isMunition(arrow)" in after and "MunitionRuntime.managed(arrow)" in after
      and "isInGround(arrow)" in after, "only our flying munitions; runtime-owned rounds untouched")
check("now - tag.getLong(NBT_LAST) < 4L" in after, "once per contact: a cancelled hit cannot pin the round")
check("hit.getLocation().subtract(vel.normalize().scale(0.5))" in after and "clearAabbPass(arrow)" in after,
      "puts it before the hull so its own impact code runs next tick")
check("stopDud(h.getLocation());" in SPIKE and '"dud_stop"' in SPIKE, "Spike NLOS: unarmed hit stops")
check("VsPhysics.shipAt(this.level(), blockHitResult.getBlockPos()) == null" in AGM1, "AGM: waterlogged hull block is a hit")
dud = SAFE.split("private static boolean dudOnForeignHull(")[1].split("\n\t}\n")[0]
check("hitShip == launch" in dud and "isOwnShipHit(projectile, hit)" in dud and "HitResult.Type.BLOCK" in dud and "discard();" in dud,
      "foreign hull blocks only")
ign = SAFE.split("public static boolean shouldIgnoreImpact(Entity projectile, HitResult hit) {")[1].split("\n\t}\n")[0]
check(ign.count("dudOnForeignHull(") == 4, "rack fuse, decoyed, freefall, dud: stop on a foreign hull")
# TC-1: the segment test moved into proximityPoint (proximity() is proximityPoint(...) != null).
prox = AIM.split("public static Vec3 proximityPoint(" if "public static Vec3 proximityPoint(" in AIM else "public static boolean proximity(")[1].split("\n    }\n")[0]
check("VsPhysics.pointVelocity(VsPhysics.shipById(level, shipId), aim).scale(1.0 / 20.0)" in prox
      and "old = old.add(step);" in prox and "next = next.subtract(step);" in prox, "proximity fuze in the target's frame")


# 6. arithmetic: the ship-relative segment catches a hull the frozen test misses
def seg_hits_slab(a, b, x0, x1):
    """does segment a->b (x only) cross the slab [x0,x1]"""
    lo, hi = min(a, b), max(a, b)
    return hi >= x0 and lo <= x1


prev, vel, ship_v = 0.0, 4.4, -3.0          # KH-38 4.4 b/t head-on vs a 1-block bulkhead closing at 3 b/t
cur = prev + vel
was = (1.5, 2.5)                            # ahead of the round at the start of the tick
now = (was[0] + ship_v, was[1] + ship_v)    # (-1.5..-0.5): they crossed this tick
check(not seg_hits_slab(prev, cur, *now), "frozen prev->cur misses the crossed bulkhead (the bug)")
check(seg_hits_slab(prev + ship_v, cur + vel - ship_v, *now), "ship-relative path hits it")
ahead = (cur + 6.0, cur + 7.0)              # 6 ahead now: met during the next tick (4.4 + 3 closing)
check(seg_hits_slab(prev + ship_v, cur + vel - ship_v, *ahead), "look-ahead fuzes a tick early, on the hull face")
check(not seg_hits_slab(prev + ship_v, cur + vel - ship_v, cur + 8.0, cur + 9.0), "not beyond one tick of closure")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} hull_contact_fuze {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
