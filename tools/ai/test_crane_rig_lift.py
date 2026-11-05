#!/usr/bin/env python3
"""RIG-5 (PL-013 flat crane): source checks of lifting VS craft with the flat crane - the physics-thread half untouched
(SHA-256 pinned), CraneRigLift a faithful copy of CraneLiftOps' main-thread half with the rig's data, the rope entry
points dispatched without touching the turret paths, lifecycle and the RIG-4 interface. RIG-5 card section 4 items 1-5.
"""
import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def read(rel):
    return (J / rel).read_text(encoding="utf-8")


def body(src, sig):
    if sig not in src:
        return ""
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0]


# ---- 1. the physics-thread half is untouched (RIG-5 review 7: pinned, line endings normalised) ----
PINNED = {
    "vs2/CraneLoadRegistry.java": "9ac46cae5373b49123256dfa0c1a20600dcd15da5430a22ca2b09a3ea52b56b3",
    "vs2/CraneLoadLink.java": "35950a547ba3e28b126b5531b30fdb64672f82c63f69bf61d791b00ddedaabb7",
    "vs2/CraneLoadStep.java": "6be011dba9bd2e1f8ce7a645e20a4e0c0167b86d682567b7fb1af786e18646cc",
    "vs2/VsCraneLoadInducer.java": "8a5dec9dd27a985d09b1f8397571ca5c927f93d18da76ef4abb2c38962972687",
    "vs2/VsDeckInducer.java": "9266ce5a1fcc6a97d6a7f61768885ebcef8329aad65422998a9be916e3e87461",
}
for rel, want in PINNED.items():
    raw = (J / rel).read_bytes().replace(b"\r\n", b"\n")
    check(hashlib.sha256(raw).hexdigest() == want, f"1. physics side unchanged: {rel}")

LIFT = read("crane/rig/CraneRigLift.java")
OLD = read("crane/CraneLiftOps.java")
ROPE = read("crane/CraneRopeOps.java")
BE = read("crane/rig/CraneBaseBlockEntity.java")
DRV = read("crane/CraneDriveBlockEntity.java")
REN = read("client/CraneCableRenderer.java")
RR = read("client/CraneRigRenderer.java")

# ---- 2. CraneRigLift follows CraneLiftOps ----
ph = body(LIFT, "private void publishHook(")
oph = body(OLD, "private static void publishHook(")
for frag in ("toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO).add(0.0, -CraneRopeOps.HOOK_EYE_DOWN, 0.0), 1.0F)",
             ".scale(20.0)", "VsPhysics.pointToWorld(crane, p, false)",
             "if (craft == null || VsPhysics.shipId(craft) != id || id == craneId) {",
             "VsCraneLoadInducer.getOrCreate(craft) != null", "VsDeckInducer.getOrCreate(crane);", "VsPhysics.wake(craft);",
             "CraneLoadRegistry.withdraw(gone, ", "len[i] = legs.get(i).length;", "at[i] = wv(legs.get(i).attach);"):
    check(frag in ph and (frag.replace("CraneRopeOps.", "CraneRopeOps.") in oph or frag.startswith("CraneLoadRegistry.withdraw")),
          f"2. publish as CraneLiftOps: {frag[:50]}")
check("CraneLoadRegistry.publish(id, hookId, new CraneLoadLink(craneId, wv(p), wv(vel), pw == null ? null : wv(pw),\n\t\t\t\t\twv(velW), at, len, now));" in ph,
      "2. the same link fields (crane ship, hook in the crane frame and the world, velocities, attach points, lengths)")
tu = body(LIFT, "static boolean takeUp(")
check("Math.max(CraneLiftOps.MIN_SLING, leg.length - step)" in tu and "s.value(row) > s.min(row) + 1.0E-3" in tu and "!hauling" in tu,
      "2. take-up: hauling at the top only, down to MIN_SLING")
ct = body(LIFT, "private static void contact(")
check("samples++ >= CraneLiftOps.CONTACT_SAMPLES" in ct and "WorldShipRayClip.hasCollisionVoxel(level, p, craftId)" in ct
      and "!n.getBoundingBox().intersects(box)" in ct, "2. pseudo-contact: 768 samples, voxel test, part box first")
check("h.distanceTo(w) >= leg.length - CraneLiftOps.SLACK" in body(LIFT, "public static boolean loadResting("), "2. set down at 0.3 slack")
check(all(f"public static final {t}" in OLD for t in ("int CONTACT_SAMPLES = 768;", "double SLACK = 0.3;", "double MIN_SLING = 0.5;",
                                                      "long TAKE_UP_SYNC = 4L;", "long PROBE_TICKS = 40L;")),
      "2. the constants are CraneLiftOps' own (made public, values unchanged)")
check(not re.search(r"\bstatic\s+final\s+(java\.util\.)?(Map|Set|WeakHashMap|HashMap)", LIFT) and "private final Map<UUID, Vec3> lastHook" in LIFT,
      "2. no static tables: per-base instance state (review 6)")
check("CraneLoadRegistry.withdraw(craft, e.getKey());" in body(LIFT, "public void release()"), "2. release withdraws what was published")

# ---- 3. the turret paths are as they were ----
ch = body(ROPE, "public static void clickHook(ServerPlayer p, AbstractContraptionEntity hookLevel, BlockPos local)")
check(ch.find("instanceof com.yourname.radaraddon.crane.rig.CranePartEntity part") >= 0
      and ch.find("instanceof com.yourname.radaraddon.crane.rig.CranePartEntity part") < ch.find("OrdinanceTelNestOps.controlOf(hookLevel)")
      and "clickRigHook(p, part);\n\t\t\treturn;" in ch and ch.count("OrdinanceTelCargoOps.toggle(hookLevel, local, p);") == 2,
      "3. clickHook: the rig dispatch first (C2 grab unreachable for a crane part), the rest as it was")
at = body(ROPE, "private static void attach(ServerPlayer p, Level level, CraneRopeHold held, BlockPos clicked, Vec3 hit)")
check(at.find("CraneBaseBlockEntity base") < at.find("OrdinanceTelBlockEntity tel = level.getBlockEntity(held.telPos)")
      and "ctrl.ropes().add(new CraneRopeLeg(hit, Math.max(0.5, d), targetId));" in at, "3. attach: rig dispatch first, the turret branch as it was")
check("if (!h.telPos.equals(tel.getBlockPos())) {" in body(ROPE, "public static void tick(OrdinanceTelBlockEntity tel)")
      and "t.putUUID(\"Hook\", hook.getUUID());" in body(ROPE, "public static ListTag writeSync(OrdinanceTelBlockEntity tel)"),
      "3. tick(tel) and writeSync(tel) as they were")
check("publishHook(level, hook, crane, craneId, now, crafts);" in body(OLD, "public static void tick(OrdinanceTelBlockEntity tel)"),
      "3. CraneLiftOps.tick as it was")
rs = body(DRV, "private void refreshStress(")
check("load = CraneLiftOps.liftedMass(level, tel);" in rs and "CraneRigLift.liftedMass(level, base)" in rs and "base.assembled()" in rs
      and DRV.find("CraneBaseBlockEntity base = tel == null") < DRV.find("refreshStress(tel, base);"),
      "3. drive stress: the turret branch as it was; a crane base's hoist by its lifted mass, base resolved first (review 8)")
osl = body(REN, "private static void slingRopes(OrdinanceTelBlockEntity be")
check("slingRopes(be.getLevel(), be.getBlockPos(), mine, eye, hook.getUUID().toString(), pt, vc, m, origin);" in osl
      and "drawSling(" not in osl, "3. the turret's slingRopes only hands over to the shared overload")
check("cable(vc, m, level, p0, p1, origin," in body(REN, "private static void drawSling("), "3. drawSling lit from the Level")
check("sendData" not in body(BE, "public void ropesChanged(") and "commanded(\"rope\");" in body(BE, "public void ropesChanged(")
      and BE.count("sendData();") == 4, "3. rope sync only through commanded() (sendData count unchanged, review 4)")

# ---- 4. lifecycle ----
tg = body(BE, "public void toggle(@Nullable ServerPlayer player)")
rm = body(BE, "public void remove()")
check(tg.find("releaseAllRopes();") >= 0 and tg.find("releaseAllRopes();") < tg.find("setTable(o.parts());")
      and rm.find("releaseAllRopes();") < rm.find("CraneRigAssembler.disassemble(") and "lift.release();\n\t\tropes.clear();" in BE,
      "4. disassembly / base broken: withdraw, then clear the ropes")
check('NBT_LEGS = "CraneRigLegs", NBT_ROPES = "CraneRigRopes"' in BE and "CraneRopeOps.writeSync(hooks, legs)" in BE,
      "4. new keys CraneRigLegs (saved) and CraneRigRopes (client, TelHookRopes format)")
check("CraneRopeHolding.noteSync(worldPosition," in body(BE, "protected void read(CompoundTag compound, boolean clientPacket)"),
      "4. client read registers the rope holders (review 1)")
th = body(ROPE, "public static void tickHeld(")
check("!base.getBlockPos().equals(part.owner())" in th and "telPos.equals" not in th, "4. held ropes matched by the hook part's owner (review 9)")
crh = body(ROPE, "static void clickRigHook(")
check("level.isLoaded(owner)" in crh and 'say(p, "rig_no_grab");' in crh and 'say(p, "not_rig_hook");' in crh, "4. rig hook: owner loaded, no C2 grab")

# ---- 5. RIG-4 interface ----
ps = body(BE, "private CraneRigProbe.Result probeStep(")
# RIG-7 flips the content (card 3.3 / 3.6): the HOIST probe no longer ignores the held craft (the hook sank into it),
# the boom's probes ignore only hanging crafts (hangingShips); the set-down check still comes first
check("CraneRigLift.loadResting(sl, worldPosition, hook, legs)" in ps and '"load set down (every sling slack)"' in ps
      and ps.find("loadResting") < ps.find("CraneRigProbe.probe(")
      and "parts.get(i).kind == CraneRigLayout.HOIST ? java.util.Set.of() : hangingShips(sl, sub);" in ps,
      "5. one HOIST predicate (set down first, then geometry) for the first probe and every retry (review 2)")
pb = body(BE, "private void probe(CraneRigServo s)")
check(pb.count("probeStep(sl, i, ") == 2, "5. both the probe and the retry go through probeStep")
check("out.add(leg.shipId);" in body(BE, "java.util.Set<Long> heldShips(int i)"), "5. ignoreShips = the crafts this hook's ropes hold")
check("slingEntry(base, part)" in RR and "CraneCableRenderer.slingRopes(level, base.getBlockPos(), mine, eye," in RR
      and "box.inflate(com.yourname.radaraddon.crane.CraneRopeOps.MAX_ROPE)" in RR, "render: slings via the shared overload, cull box widened (review 10)")

# ---- resources ----
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    miss = [k for k in ("message.radaraddon.crane_rope.not_rig_hook", "message.radaraddon.crane_rope.rig_no_grab") if k not in d]
    check(not miss, f"{lang}: new rope keys {miss}")
check((ROOT / "工作经验/tech/TK-013-crane-flat-rig.md").exists() and "TK-013" in (ROOT / "工作经验/tech/INDEX.md").read_text(encoding="utf-8")
      and "TK-013" in (ROOT / "工作经验/tech/TK-005-nested-contraption.md").read_text(encoding="utf-8"), "TK-013, its index line, TK-005 pointer")
check("net.minecraft.client" not in LIFT + BE, "common classes carry no client classes")
print(f"test_crane_rig_lift: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
