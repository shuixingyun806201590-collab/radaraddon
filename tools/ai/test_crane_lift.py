"""Crane hook lifts VS craft (LIFT, PL-012). Stage L1: sling ropes pulled from the hook and hooked onto a VS craft,
kept / synced / drawn with micro-physics, and the hook's lowering probe that also sees VS craft and (for a crane on a
ship) the ground.
- javac harness on the real CraneRopeSim (taut rope pulls straight, slack rope sags to its length, ends pinned, a held
  rope settles, a huge frame time does not blow it up); mutations must fail.
- source contracts for the server rules (pull / put back / let go / hook onto a craft, refusals, drop when the player
  leaves), storage, sync, client click swallow, rendering frames, probe.
Run: python tools/ai/test_crane_lift.py
"""
from pathlib import Path
import json
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
SIM = (J / "crane/CraneRopeSim.java").read_text(encoding="utf-8")
OPS_R = (J / "crane/CraneRopeOps.java").read_text(encoding="utf-8")
LEG = (J / "crane/CraneRopeLeg.java").read_text(encoding="utf-8")
HOLDING = (J / "crane/CraneRopeHolding.java").read_text(encoding="utf-8")
INTER = (J / "crane/CraneHookInteraction.java").read_text(encoding="utf-8")
CTRL = (J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8")
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
TELBE = (J / "ordnance/OrdinanceTelBlockEntity.java").read_text(encoding="utf-8")
GUN = (J / "ordnance/OrdinanceTelGunner.java").read_text(encoding="utf-8")
REN = (J / "client/CraneCableRenderer.java").read_text(encoding="utf-8")
CLI = (J / "client/CraneRopeClient.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, sig):
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0] if sig in src else ""


HARNESS = r"""
import com.yourname.radaraddon.crane.CraneRopeSim;
public class RopeHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static double len(CraneRopeSim s) {
        double L = 0;
        for (int i = 0; i < s.nodes() - 1; i++) {
            double dx = s.x(i + 1) - s.x(i), dy = s.y(i + 1) - s.y(i), dz = s.z(i + 1) - s.z(i);
            L += Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        return L;
    }
    static double motion(CraneRopeSim s, double[] prev) {
        double m = 0;
        for (int i = 0; i < s.nodes(); i++) {
            m = Math.max(m, Math.abs(s.y(i) - prev[i]));
            prev[i] = s.y(i);
        }
        return m;
    }
    public static void main(String[] a) {
        // taut: 10 apart, 5 of rope - pulled straight between the ends
        CraneRopeSim t = new CraneRopeSim(12);
        for (int k = 0; k < 300; k++) t.step(0, 0, 0, 10, 0, 0, 0, -1, 0, 5, 1 / 60.0, 8);
        double worst = 0;
        for (int i = 0; i < t.nodes(); i++) worst = Math.max(worst, Math.abs(t.y(i)));
        ok(worst < 0.15, "taut rope pulls straight (worst sag " + worst + ")");
        ok(t.x(0) == 0 && t.y(0) == 0 && t.x(11) == 10 && t.y(11) == 0, "ends pinned exactly");
        // slack: 4 apart, 8 of rope - hangs below the ends, about its own length
        CraneRopeSim s = new CraneRopeSim(12);
        double[] prev = new double[12];
        double mv = 9;
        for (int k = 0; k < 600; k++) {
            s.step(0, 0, 0, 4, 0, 0, 0, -1, 0, 8, 1 / 60.0, 8);
            if (k >= 590) mv = motion(s, prev); else motion(s, prev);
        }
        ok(s.y(6) < -2.0 && s.y(5) < -2.0, "slack rope sags (middle at " + s.y(6) + ")");
        ok(Math.abs(len(s) - 8) < 0.4, "slack rope keeps its length (" + len(s) + ")");
        ok(mv < 0.01, "slack rope settles (still moving " + mv + ")");
        // kicked (one end jerked 3 blocks sideways for 5 frames): drag brings it to rest within 250 frames
        for (int i = 0; i < 12; i++) prev[i] = s.y(i);
        for (int k = 0; k < 5; k++) s.step(0, 0, 0, 4, 3, 0, 0, -1, 0, 8, 1 / 60.0, 8);
        int settled = -1;
        for (int k = 0; k < 600; k++) {
            s.step(0, 0, 0, 4, 0, 0, 0, -1, 0, 8, 1 / 60.0, 8);
            if (motion(s, prev) < 0.002 && settled < 0) settled = k;
        }
        ok(settled >= 0 && settled < 250, "a kicked rope comes to rest (" + settled + " frames)");
        // a sagging rope pulled taut (the craft swings out / is lifted): straight within 12 frames
        CraneRopeSim u = new CraneRopeSim(12);
        for (int k = 0; k < 600; k++) u.step(0, 0, 0, 4, 0, 0, 0, -1, 0, 8, 1 / 60.0, 8);
        int taut = -1;
        for (int k = 0; k < 200; k++) {
            u.step(0, 0, 0, 12, 0, 0, 0, -1, 0, 8, 1 / 60.0, 8);
            double w = 0;
            for (int i = 0; i < 12; i++) w = Math.max(w, Math.abs(u.y(i)));
            if (w < 0.3 && taut < 0) taut = k;
        }
        ok(taut >= 0 && taut <= 12, "pulled taut it straightens at once (" + taut + " frames)");
        // gravity along another frame's down (crane on a ship): sags that way
        CraneRopeSim g = new CraneRopeSim(12);
        for (int k = 0; k < 600; k++) g.step(0, 0, 0, 0, 4, 0, 1, 0, 0, 8, 1 / 60.0, 8);
        ok(g.x(6) > 2.0, "sags along the given down");
        // a frame hitch (huge dt) and a jumping end must not blow it up
        CraneRopeSim j = new CraneRopeSim(12);
        boolean fin = true;
        double worstY = 0;
        for (int k = 0; k < 100; k++) {
            j.step(0, 0, 0, 3, 0, 0, 0, -1, 0, 6, k == 50 ? 10.0 : 1 / 60.0, 8);
            for (int i = 0; i < j.nodes(); i++) {
                fin &= Double.isFinite(j.x(i)) && Double.isFinite(j.y(i));
                if (k >= 50) worstY = Math.max(worstY, Math.abs(j.y(i)));
            }
        }
        ok(fin && worstY < 10, "a frame hitch does not throw the rope (worst " + worstY + ")");
        CraneRopeSim jj = new CraneRopeSim(12);
        for (int k = 0; k < 100; k++) jj.step(0, 0, 0, 3 + (k % 2) * 20, 0, 0, 0, -1, 0, 6, 1 / 60.0, 8);
        boolean fin2 = true;
        for (int i = 0; i < jj.nodes(); i++) fin2 &= Double.isFinite(jj.x(i)) && Math.abs(jj.y(i)) < 100;
        ok(fin2, "a jumping end keeps it finite and bounded");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("gravity upward", "x[k + c] += v + acc * (c == 0 ? gx : c == 1 ? gy : gz);", "x[k + c] += v - acc * (c == 0 ? gx : c == 1 ? gy : gz);"),
    ("no drag", "public static final double GRAVITY = 14.0, DAMP = 0.96;", "public static final double GRAVITY = 14.0, DAMP = 1.0;"),
    ("segment length wrong", "double seg = Math.max(1.0e-3, length) / (n - 1);", "double seg = Math.max(1.0e-3, length) / (n + 3);"),
    ("one constraint pass", "for (int it = 0; it < Math.max(1, iterations); it++) {", "for (int it = 0; it < 1; it++) {"),
    ("no frame-time clamp", "double h = Math.max(0.0, Math.min(dt, 0.05));", "double h = Math.max(0.0, dt);"),
]


def run(src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/crane"
        pkg.mkdir(parents=True)
        (pkg / "CraneRopeSim.java").write_text(src, encoding="utf-8")
        (t / "RopeHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(pkg / "CraneRopeSim.java"), str(t / "RopeHarness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-300:]
        return subprocess.run([java, "-cp", str(t / "out"), "RopeHarness"], capture_output=True, text=True, timeout=120).stdout


res = run(SIM)
if res is None:
    print("skip: no javac/java")
else:
    for line in res.splitlines():
        if line.startswith("FAIL"):
            print("  harness", line)
    check("HARNESS fails=0" in res, "CraneRopeSim harness passes")
    for name, a, b in MUTATIONS:
        check(a in SIM, "mutation site present: " + name)
        out = run(SIM.replace(a, b))
        check(out is not None and "HARNESS fails=0" not in out, "mutation caught: " + name)

# ---- server rules ----
ch = body(OPS_R, "public static void clickHook(ServerPlayer p, AbstractContraptionEntity hookLevel, BlockPos local) {")
check("!ctrl.hoist()" in ch and ch.count("OrdinanceTelCargoOps.toggle(hookLevel, local, p);") == 2,
      "a hook block that is not a hook level, or sneak with no ropes: the C2 grab / release as before")
check("p.isShiftKeyDown()" in ch and "ctrl.ropes().clear();" in ch and 'say(p, "released");' in ch, "sneak: let every rope go")
check('held.hookId.equals(hookLevel.getUUID())' in ch and 'say(p, "back");' in ch, "click the hook holding its rope: put it back")
check("ctrl.ropes().size() + holders(hookLevel.getUUID()) >= MAX_LEGS" in ch and "HELD.put(" in ch and 'say(p, "take");' in ch,
      "pull a rope (at most 4 per hook, held ones included)")
check(ch.count("tel.sendData();") >= 3, "every change goes out in the turret packet")
rc = body(OPS_R, "public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {")
check("event.getLevel().isClientSide()" in rc and "HELD.get(sp.getUUID())" in rc and "event.setCanceled(true);" in rc
      and "event.getHitVec().getLocation()" in rc, "server: a held rope takes the block click (no use / placement), hit point kept")
at = body(OPS_R, "private static void attach(ServerPlayer p, Level level, CraneRopeHold held, BlockPos clicked, Vec3 hit) {")
check("VsPhysics.shipAt(level, clicked)" in at and 'say(p, "not_ship");' in at, "only onto a VS craft")
check("VsPhysics.shipAt(level, held.telPos)" in at and 'say(p, "own_ship");' in at, "never onto the ship the crane stands on")
check("d > MAX_ROPE" in at and "ctrl.ropes().size() >= MAX_LEGS" in at, "at most 24 blocks, at most 4 ropes")
check("ctrl.ropes().add(new CraneRopeLeg(hit, Math.max(0.5, d), targetId));" in at and "VsPhysics.pointToWorld(target, hit, false)" in at,
      "hooked at the craft's shipyard point (rides the craft), rope = current distance")
tk = body(OPS_R, "public static void tick(OrdinanceTelBlockEntity tel) {")
check("HOLD_RANGE" in tk and "HELD.remove(e.getKey());" in tk, "a held rope drops when its player is gone or walks off")
check("PlayerLoggedOutEvent" in OPS_R and "PlayerChangedDimensionEvent" in OPS_R, "dropped on logout / level change")
hw = body(OPS_R, "public static Vec3 hookWorld(Level level, BlockPos telPos, Entity hookLevel) {")
check("VsPhysics.shipAt(level, telPos)" in hw and "VsPhysics.pointToWorld(crane, p, false)" in hw,
      "hook point to the world: through the crane ship's transform when the crane stands on a ship")
ws = body(OPS_R, "public static ListTag writeSync(OrdinanceTelBlockEntity tel) {")
check('t.putUUID("Hook"' in ws and 't.put("Legs"' in ws and 't.put("Holders", holders);' in ws, "sync: per hook its ropes and holders")
check('t.putDouble("L", length);' in LEG and 't.putLong("Ship", shipId);' in LEG and "CraneRopeOps.MAX_LEGS" in LEG, "rope data")
# ---- storage / sync / entry points ----
check('NBT_HOOK_LEGS = "TelHookLegs"' in CTRL and "t.put(NBT_HOOK_LEGS, com.yourname.radaraddon.crane.CraneRopeLeg.saveAll(ropes));" in CTRL
      and CTRL.count("CraneRopeLeg.loadAll(") >= 2, "ropes saved with the hook level (new key TelHookLegs), read on restore and load")
check('compound.put("TelHookRopes", com.yourname.radaraddon.crane.CraneRopeOps.writeSync(this));' in TELBE
      and 'ropeSync = compound.getList("TelHookRopes"' in TELBE and "CraneRopeHolding.noteSync(getBlockPos(), ropeSync);" in TELBE,
      "turret client packet carries the ropes (new key TelHookRopes)")
check("com.yourname.radaraddon.crane.CraneRopeOps.tick(this);" in body(TELBE, "public void tick() {"), "turret tick drops stale holds")
check("CraneRopeOps.clickHook(sp, contraptionEntity, localPos);" in INTER, "right click on the hook goes to the rope rules")
check("if (!com.yourname.radaraddon.crane.CraneRopeOps.releaseAll(root, p)) {" in GUN, "seat M: let the ropes go first, else C2")
check("net.minecraft.client" not in HOLDING and "public static boolean holds(UUID player)" in HOLDING,
      "holder state reachable from common code carries no client classes")
check("CraneRopeHolding.holds(mc.player.getUUID())" in CLI and "event.setCanceled(true);" in CLI and "Dist.CLIENT" in CLI,
      "client: no local use / placement while holding a rope (the packet still goes to the server)")
# ---- probe ----
hs = body(OPS, "private static void hoistServer(")
check("|| hoistShipBlocked(world, host, child, ctrl, next - len)" in hs, "lowering also asks the world / ship probe")
hb = body(OPS, "static boolean hoistShipBlocked(")
check("VsPhysics.pointToWorld(crane, p, false)" in hb and "WorldShipRayClip.clip(world, p, to, skip)" in hb
      and "VsPhysics.directionToWorld(crane, new Vec3(0, -1, 0), false)" in hb,
      "bottom samples to the world (crane ship transform), rayed along the turret's down, own ship skipped")
check("held.contains(hit.shipId())" in hb and "WorldShipRayClip.clipWorld(world, p, to)" in hb,
      "a craft this hook holds does not stop it (it is being set down); the ground under it does")
check("rays >= HOIST_RAYS" in hb, "bounded rays per step")
# ---- rendering ----
check("slingRopes(be, n, pt, vc, ms.last().pose(), origin);" in REN and "if (top.y - bottom.y >= 0.02) {" in REN,
      "slings drawn for every hook level, also with the hoist rope fully in")
sl = body(REN, "private static void slingRopes(")
check("VsPhysics.pointToWorld(craft, leg.attach, true)" in sl and "toFrame(crane, w)" in sl and "directionToLocal(crane, g, true)" in sl,
      "craft point: its render transform to the world, then into the crane ship's frame; gravity likewise")
check("p.getPosition(pt)" in sl and "#h" in sl, "a held rope runs to the holder's hand")
check("new CraneRopeSim(SLING_NODES)" in REN and "sim.step(" in REN and "pruneSims();" in sl, "micro-physics per rope, idle ones dropped")
# ---- resources ----
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    keys = [f"message.radaraddon.crane_rope.{k}" for k in ("take", "back", "full", "released", "dropped", "not_ship",
                                                           "own_ship", "too_far", "attached")]
    missing = [k for k in keys if k not in d]
    check(not missing, f"{lang}: rope messages {missing}")
check((ROOT / "docs/ai/tasks/2026-11-03-crane-lift.md").exists(), "task card LIFT")

print(f"test_crane_lift: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
