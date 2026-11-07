#!/usr/bin/env python3
"""RIG-S1 (user 11-06, a flat crane on a VS ship on the dedicated server: "伸缩臂伸出去就会这样" - boom head and hook adrift
above the boom, "伸缩臂来回抽搐", "钢索无法攀爬", single player fine). Evidence (server + client latest.log): base in the
shipyard (ship 2359), slide part pivot at chunk-local z 15 so any extension puts its entity in the next chunk, past the
hull - a chunk VS never sends the client (no ship blocks). After rejoining the client claimed rows 0 and 1 only.
Root cause: a part entity in a chunk this side has not loaded does not tick, so (1) its previous pose froze where it
left the loaded chunks and every frame was drawn between that and the base's current pose, (2) it never claimed its row,
so the base never posed it and the climbable rope (hook part) did not exist on the client.
Checks: the owner keeps the previous pose when the part did not tick; the base binds unclaimed rows itself (server by
UUID, client near the expected pose); evidence lines; nothing else changed (sync calls, old anchors); plus a numeric model
of the frame-to-frame jump with and without the fix.
"""
import re
from pathlib import Path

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


part = (J / "crane/rig/CranePartEntity.java").read_text(encoding="utf-8")
be = (J / "crane/rig/CraneBaseBlockEntity.java").read_text(encoding="utf-8")

# 1. the owner keeps the previous pose when the part did not tick (setPose itself untouched: RIG-2's test_crane_rig
#    still holds - prevRot is the tick's snapshot, never written by setPose; beforePose is the one sanctioned exception)
bp = part.split("public void beforePose() {", 1)[1].split("\n\t}\n", 1)[0]
check("if (!tickedSincePose) {" in bp and "System.arraycopy(rot, 0, prevRot, 0, prevRot.length);" in bp
      and "xo = xOld = getX();" in bp and "yo = yOld = getY();" in bp and "zo = zOld = getZ();" in bp,
      "1. beforePose: a part that did not tick takes the snapshot (previous rotation and position = the last pose)")
check(bp.rstrip().endswith("tickedSincePose = false;"), "1. beforePose clears the flag")
sp = part.split("public void setPose(Vec3 anchor, double[] q) {", 1)[1].split("\n\t}\n", 1)[0]
check("prevRot" not in sp and "tickedSincePose" not in sp, "1. setPose unchanged (no previous-pose write: RIG-2)")
tc = part.split("protected void tickContraption() {", 1)[1].split("\n\t}\n", 1)[0]
check(tc.strip().startswith("prevRot = rot.clone();\n\t\ttickedSincePose = true;"),
      "1. tickContraption: snapshot first (RIG-2), then the flag")
check("private boolean tickedSincePose = true;" in part, "1. a new entity counts as ticked (its first pose is not double-booked)")
check("public void snapPose(Vec3 anchor, double[] q) {\n\t\tsetPose(anchor, q);\n\t\tprevRot = rot.clone();" in part,
      "1. snapPose still writes the previous pose after setPose (RIG-2 review 2)")
loop = be.split("rebind(pose);", 1)[1]
bpm = re.search(r"^\s*e\.beforePose\(\);\s*$", loop, re.M)
spm = re.search(r"^\s*e\.setPose\(", loop, re.M)
check(bpm is not None and spm is not None and bpm.start() < spm.start(), "1. the base calls beforePose right before setPose")

# 2. the base binds rows whose part never claimed itself
tick = be.split("CraneRigKinematics.Pose[] pose = CraneRigKinematics.solve(facing().get3DDataValue(), rows, s.values());", 1)[1]
check(re.match(r"\s*rebind\(pose\);", tick) is not None and tick.find("rebind(pose);") < tick.find("e.setPose("),
      "2. rebind runs after the kinematics and before the parts are posed")
rb = be.split("private void rebind(CraneRigKinematics.Pose[] pose) {", 1)[1].split("\n\t}\n", 1)[0]
check("level.getGameTime() % REBIND_TICKS != 0L" in rb and "static final int REBIND_TICKS = 10;" in be,
      "2. throttled (every 10 ticks)")
check("have != null && have.isAlive()" in rb and "continue;" in rb, "2. a bound live part is left alone")
check("sl.getEntity(id) instanceof CranePartEntity e && e.isAlive()" in rb, "2. server: by UUID")
check("level.getEntitiesOfClass(CranePartEntity.class, box," in rb and "id.equals(c.getUUID())" in rb
      and "worldPosition.getX() + a[0]" in rb and ".inflate(REBIND_REACH)" in rb, "2. client: the UUID near where the pose puts it")
check("bound.put(id, new WeakReference<>(found));" in rb, "2. found: bound like a claim")
check("bound by the base" in rb and "not ticked or sent to players" in rb and "unloadedLogged |= 1L << i;" in rb,
      "2. evidence lines: bound by the base / server part in a chunk not loaded (once per row)")
check("unloadedLogged = 0L;" in be.split("private void setTable(", 1)[1].split("\n\t}\n", 1)[0], "2. once per assembly")
check("posed while not ticking" in bp and "notTickingLogged = true;" in bp, "1. evidence line: posed while not ticking (once per entity)")
check("level.isLoaded(BlockPos.containing(have" in rb and "getChunk" not in rb and "addRegionTicket" not in rb,
      "2. reads only: no chunk is loaded (TK-013 / probe rule)")

# 5. extras drawn by the root part (a part past the hull is never rendered by vanilla: its section is never built)
RR = (J / "client/CraneRigRenderer.java").read_text(encoding="utf-8")
rd = RR.split("public static void render(CranePartEntity part, float pt, PoseStack ms, MultiBufferSource buffers) {", 1)[1]
rd = rd.split("\n\t}\n", 1)[0]
check(re.search(r"if \(base\.rowOf\(part\.getUUID\(\)\) != 0\) \{\s*return;", rd) is not None,
      "5. render: only the root part draws (the others return)")
check("CranePartEntity p = base.boundPart(r);" in rd and re.search(r"^\s*extras\(base, p, origin, pt, ms, buffers\);", rd, re.M),
      "5. render: the root draws every bound part's extras, relative to its own origin")
ex = RR.split("private static void extras(", 1)[1].split("\n\t}\n", 1)[0]
check("UnaryOperator<Vec3> map = l -> part.renderPoint(l, pt).subtract(origin);" in ex and "foot(part, row," in ex
      and "sleeves(part, row, child, (float) base.jointValue(c, pt)," in ex and "rope(part, row, parts.get(row.parent), base.boundPart(row.parent)," in ex
      and "sheaveCables(base, part, i, level, pt, m, nm, origin, buffers);" in ex and "slingRopes(level, base.getBlockPos(), mine, eye," in ex,
      "5. extras: the same foot / inner sections / hoist rope / sheave cables / slings, positions relative to the drawer's origin")
cb = RR.split("public static AABB cullBox(CranePartEntity part) {", 1)[1].split("\n\t}\n", 1)[0]
check("if (i == 0) {" in cb and "box = box.minmax(b);" in cb and "cullBox(p)" in cb and "for (int r = 1; r < parts.size(); r++)" in cb,
      "5. cullBox: the root's box holds every part's box (drawn whenever any part is on screen)")
check(RR.count("CraneRigDraw.panels(") == 2 and RR.count("CraneRigDraw.chords(") == 2, "5. no extra draw calls (RIG-8 counts)")

# 3. nothing else changed
check(be.count("sendData();") == 4, "3. sendData() still 4 calls (RIG-2 sync)")
check("public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {" in part
      and "if (level != null && level.isClientSide() && !owned) {" in part, "3. lerpTo rule unchanged")

# 4. numeric model: a part moving 0.4 block per tick, not ticking from tick 5 on. Drawn = prev + pt * (now - prev):
# the span swept between partial tick 0 and 1 of one tick is |now - prev| - with a frozen prev it grows every tick
# (the head drawn anywhere between where it left the loaded chunks and where it is: adrift, twitching).
def spans(fixed):
    x = prev = 0.0
    ticked = True
    out = []
    for t in range(1, 40):
        if t < 5:
            prev = x
            ticked = True
        if fixed and not ticked:
            prev = x
        ticked = False
        x = 0.4 * t
        out.append(abs(x - prev))
    return out


old, new = max(spans(False)), max(spans(True))
check(old > 5.0 and new <= 0.4 + 1e-9,
      f"4. model: without the fix one tick sweeps {old:.1f} blocks (frozen previous pose); with it {new:.2f}, the part's own step")
print(f"test_crane_rig_ship: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
