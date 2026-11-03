"""Crane cable sheaves (PL-011 "拉索滑轮", user 11-03: a sheave on a tall mast, one at the boom's front, the steel
cable links itself). Covers CraneCableMath.link (compiled with javac when available): nested sheaves link to the nearest
sheave on an ancestor level (never a sibling / own level / descendant), root sheaves are only targets, too-long pairs
are dropped, cable pieces; mutations must fail; source contracts for the renderer and the block; resources.
Run: python tools/ai/test_crane_cable.py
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
MATH = (J / "crane/CraneCableMath.java").read_text(encoding="utf-8")
REN = (J / "client/CraneCableRenderer.java").read_text(encoding="utf-8")
TREN = (J / "client/OrdinanceTelRenderer.java").read_text(encoding="utf-8")
BLOCK = (J / "crane/CraneCableSheaveBlock.java").read_text(encoding="utf-8")
MOD = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
import com.yourname.radaraddon.crane.CraneCableMath;
import java.util.List;
public class CableHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static String s(List<int[]> l) { StringBuilder b = new StringBuilder(); for (int[] p : l) b.append(p[0]).append('>').append(p[1]).append(' '); return b.toString().trim(); }
    public static void main(String[] a) {
        // levels: 0 root (mast), 1 luff level on 0 (boom), 2 boom extension on 1 (payload), 3 another turret on 0
        int[] parent = {-1, 0, 1, 0};
        // sheaves: 0 mast top (root), 1 boom front (level 1), 2 payload (level 2), 3 on the side turret (level 3),
        //          4 a second root sheave far away
        int[] level = {0, 1, 2, 3, 0};
        int[][] pos = {{0, 6, 0}, {4, 2, 0}, {7, 1, 0}, {0, 3, 5}, {0, 6, 40}};
        List<int[]> l = CraneCableMath.link(level, parent, pos);
        ok(s(l).equals("1>0 2>1 3>0"), "boom and side turret to the mast, payload to the boom front (nearest ancestor sheave): " + s(l));
        // payload far below the boom but right under the mast: still only ancestors, nearest wins
        int[][] pos3 = {{0, 6, 0}, {4, 2, 0}, {0, 5, 0}, {0, 3, 5}, {0, 6, 40}};
        ok(s(CraneCableMath.link(level, parent, pos3)).equals("1>0 2>0 3>0"), "payload right under the mast links to the mast");
        // a sheave on the boom is nearer to the payload's - still never linked downward / sideways
        int[][] pos2 = {{0, 6, 0}, {4, 2, 0}, {4, 2, 1}, {4, 2, 2}, {0, 6, 40}};
        List<int[]> l2 = CraneCableMath.link(level, parent, pos2);
        ok(s(l2).equals("1>0 2>1 3>0"), "payload links to the boom (its nearer ancestor), the side turret not to the boom: " + s(l2));
        // root sheaves alone: nothing
        ok(CraneCableMath.link(new int[] {0, 0}, new int[] {-1}, new int[][] {{0, 0, 0}, {1, 0, 0}}).isEmpty(), "root sheaves are only targets");
        // too long
        ok(CraneCableMath.link(new int[] {0, 1}, new int[] {-1, 0}, new int[][] {{0, 0, 0}, {60, 0, 0}}).isEmpty(), "longer than MAX_LENGTH: not linked");
        ok(CraneCableMath.link(new int[] {0, 1}, new int[] {-1, 0}, new int[][] {{0, 0, 0}, {40, 0, 0}}).size() == 1, "40 blocks: linked");
        // two boom sheaves, one mast sheave: both link to it
        List<int[]> two = CraneCableMath.link(new int[] {0, 1, 1}, new int[] {-1, 0}, new int[][] {{0, 6, 0}, {3, 2, 0}, {5, 2, 0}});
        ok(s(two).equals("1>0 2>0"), "two boom sheaves both go to the mast, never to each other: " + s(two));
        // ancestor
        int[] chain = {-1, 0, 1, 2, 3};
        ok(CraneCableMath.ancestor(chain, 0, 4) && CraneCableMath.ancestor(chain, 2, 4) && !CraneCableMath.ancestor(chain, 4, 2)
                && !CraneCableMath.ancestor(chain, 3, 3), "ancestor: strict, up the chain only");
        ok(CraneCableMath.pieces(0.2) == 1 && CraneCableMath.pieces(3.0) == 3 && CraneCableMath.pieces(3.01) == 4, "one piece per block");
        // drum turns: cable length over the drum circumference; 1 m of cable on a 5 px drum = 1/(2 pi 5/16) turns
        ok(Math.abs(CraneCableMath.drumTurns(2 * Math.PI * 0.3125, 0.3125) - 1.0) < 1e-9, "one circumference of cable = one turn");
        ok(Math.abs(CraneCableMath.drumTurns(1.0, 0.3125) - 0.5092958) < 1e-6, "1 block of cable on a 5 px drum = 0.509 turns");
        ok(CraneCableMath.drumTurns(3.0, 0.0) == 0.0, "no drum: no turn (no divide by zero)");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("any level links", "if (j == i || !ancestor(parent, level[j], li)) {", "if (j == i) {"),
    ("same level counts as ancestor", "for (int at = parent[b], n = 0;", "for (int at = b, n = 0;"),
    ("farthest instead of nearest", "if (d < bestD) {", "if (d < bestD || best < 0 || d > 0) {"),
    ("drum turns by diameter", "return radius <= 0 ? 0.0 : length / (2.0 * Math.PI * radius);", "return radius <= 0 ? 0.0 : length / (Math.PI * radius);"),
    ("drum turns unguarded", "return radius <= 0 ? 0.0 : length / (2.0 * Math.PI * radius);", "return length / (2.0 * Math.PI * radius);"),
    ("no length limit", "if (best >= 0 && bestD <= (long) (MAX_LENGTH * MAX_LENGTH)) {", "if (best >= 0) {"),
]


def run(src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/crane"
        pkg.mkdir(parents=True)
        (pkg / "CraneCableMath.java").write_text(src, encoding="utf-8")
        (t / "CableHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(pkg / "CraneCableMath.java"), str(t / "CableHarness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-300:]
        return subprocess.run([java, "-cp", str(t / "out"), "CableHarness"], capture_output=True, text=True, timeout=60).stdout


res = run(MATH)
if res is None:
    print("skip: no javac/java")
else:
    for line in res.splitlines():
        if line.startswith("FAIL"):
            print("  harness", line)
    check("HARNESS fails=0" in res, "CraneCableMath harness passes")
    for name, a, b in MUTATIONS:
        check(a in MATH, "mutation site present: " + name)
        out = run(MATH.replace(a, b))
        check(out is not None and "HARNESS fails=0" not in out, "mutation caught: " + name)

check("CraneCableRenderer.render(be, partialTicks, ms, bufferSource);" in TREN, "cables drawn by the never-culled TEL renderer")
check("OrdinanceTelNestOps.address(root, n, p)" in REN and "CraneCableMath.link(" in REN, "pairs chosen in the root's assembly frame")
check(REN.count(".toGlobalVector(anchor(levels.get(level[pr[") == 2, "both cable ends through their own structure (follows luff / slew / extension)")
an = REN.split("static Vec3 anchor(")[1].split("\n\t}\n")[0]
check("HEAD_UP" in an and "HEAD_FORWARD" in an and "DRUM_UP" in an and "CraneBoomHeadBlock" in an,
      "cable meets the drum top / the boom head's drum, not the block centre (user 11-03: clipping)")


def const(name):
    import re
    m = re.search(name + r" = ([0-9.]+) / 16\.0", REN)
    return float(m.group(1)) if m else None


HEAD_UP, HEAD_FWD, DRUM_UP = const("HEAD_UP"), const("HEAD_FORWARD"), const("DRUM_UP")
hm2 = json.loads((RES / "assets/radaraddon/models/block/crane_boom_head.json").read_text(encoding="utf-8"))
# head anchor in model pixels (model faces north: forward = -z); the head drum's axle is 1 px up, 6 px forward
ax, ay, az = 8.0, 8.0 + (HEAD_UP or 0), 8.0 - (HEAD_FWD or 0)
check(HEAD_UP is not None and abs(((ay - 9.0) ** 2 + (az - 2.0) ** 2) ** 0.5 - 5.0) < 0.3,
      f"boom head anchor (y {ay}, z {az} px) lies on the drum (centre y 9, z 2, r 5)")
check(az > 2.0 and ay > 9.0, "anchor on the drum's rear-top, where a cable from behind and above touches it")
inside = [el["name"] for el in hm2["elements"] if not el["name"].startswith("drum")
          and all(el["from"][i] < v < el["to"][i] for i, v in enumerate((ax, ay, az)))]
check(not inside, f"no part of the boom head around the cable's end (user 11-03 穿模): {inside}")
# along the cable towards the mast (back and up, 45 deg): nothing but the drum for 3 px
ray = [(ax, ay + t * 0.707, az + t * 0.707) for t in (0.5, 1.5, 3.0)]
hit = [el["name"] for el in hm2["elements"] if not el["name"].startswith("drum")
       for q in ray if all(el["from"][i] < q[i] < el["to"][i] for i in range(3))]
check(not hit, f"the hood leaves the rear-top open for the incoming cable: {hit}")
sm2 = json.loads((RES / "assets/radaraddon/models/block/crane_cable_sheave.json").read_text(encoding="utf-8"))
drum_top = max(el["to"][1] for el in sm2["elements"] if el["name"].startswith("drum"))
check(DRUM_UP is not None and abs(8.0 + DRUM_UP - drum_top) < 0.01, f"sheave anchor on its drum top ({drum_top} px)")
# turning drums (user 11-03: "还有动画")
check("CraneCableMath.drumTurns(lengths[i], DRUM_RADIUS)" in REN and ", turn, pt, origin)" in REN
      and ", -turn, pt, origin)" in REN, "both drums turn with the cable's length, in opposite senses")
dr = REN.split("private static void drum(")[1].split("\n\t}\n")[0]
check("n.toGlobalVector(" in dr and "turns - (float) Math.floor(turns)" in dr and "getClockWise()" in dr,
      "drum skin through its own structure, axle across FACING, texture scrolled by the turn fraction")
check("RenderType.entityCutoutNoCull(DRUM)" in REN and "telescopic_boom_drum.png" in REN, "drum skin uses the drum texture")
m_skin = __import__("re").search(r"DRUM_RADIUS = ([0-9.]+) / 16\.0, DRUM_SKIN = ([0-9.]+) / 16\.0", REN)
skin = float(m_skin.group(2)) if m_skin else 0
check(m_skin and float(m_skin.group(1)) < skin < 6.0, "skin just outside the 5 px model drum")
crown = min(el["from"][1] for el in hm2["elements"] if el["name"] == "hood crown")
check(9.0 + skin <= crown, f"turning skin top flat ({9 + skin} px) stays under the hood crown ({crown} px)")
# skin half-lengths fit between the side plates / sheave frame
check("double half = (head ? 5.0 : 4.0) / 16.0;" in dr, "skin length: head 10 px (x 3..13), sheave 8 px")
west = max(el["to"][0] for el in hm2["elements"] if el["name"] == "plate west")
east = min(el["from"][0] for el in hm2["elements"] if el["name"] == "plate east")
check(west <= 3 and east >= 13, "head skin between the side plates")
check("SOCKET_LENGTH" in REN and REN.count("quad(vc, m, e0.add(c0)") == 1 and "new Vec3[] {a, b}" in REN,
      "rope sockets at both cable ends")
check("new WeakHashMap<>()" in REN and "computeIfAbsent" in REN, "sheave scan cached per structure, released with it")
check("RenderLevelStageEvent" not in REN and "Tesselator" not in REN, "no world-stage drawing")
check("CraneCableMath.pieces(len)" in REN, "cable drawn in one-block pieces")
check("BlockStateProperties.HORIZONTAL_FACING" in BLOCK and "ctx.getHorizontalDirection()" in BLOCK and "EntityBlock" not in BLOCK,
      "sheave upright, facing along the cable (drum axle across it), no block entity")
sm = json.loads((RES / "assets/radaraddon/models/block/crane_cable_sheave.json").read_text(encoding="utf-8"))
axle = [el for el in sm["elements"] if el["name"] == "axle"][0]
check(axle["to"][0] - axle["from"][0] == 16 and axle["to"][2] - axle["from"][2] == 2,
      "facing north: the drum's axle runs east-west, across a north-south cable (user 11-03: drum was sideways)")
check(all("lug" not in v for v in sm["textures"].values()) and sm["textures"]["drum"].endswith("telescopic_boom_drum"),
      "iron drum and flanges, no brass (user 11-03: iron colour)")
check('"crane_cable_sheave", com.yourname.radaraddon.crane.CraneCableSheaveBlock::new' in MOD, "new block / item IDs")
bs = json.loads((RES / "assets/radaraddon/blockstates/crane_cable_sheave.json").read_text(encoding="utf-8"))
check(len(bs["variants"]) == 4, "blockstate: 4 horizontal facings")
for p in ("assets/radaraddon/models/block/crane_cable_sheave.json", "assets/radaraddon/models/item/crane_cable_sheave.json",
          "assets/radaraddon/textures/block/crane_cable.png", "data/radaraddon/loot_tables/blocks/crane_cable_sheave.json",
          "data/radaraddon/recipes/crane_cable_sheave.json"):
    check((RES / p).exists(), "resource " + p)
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    for k in ("block.radaraddon.crane_cable_sheave", "radaraddon.crane_cable_sheave.tooltip"):
        check(k in d, f"{lang} {k}")
check((ROOT / "docs/ai/previews/telescopic-boom/telescopic-boom-cable.png").exists(), "preview with mast and cable")

# ---- boom head (吊臂头, user 11-03 reference) ----
HEAD = (J / "crane/CraneBoomHeadBlock.java").read_text(encoding="utf-8")
check("extends CraneCableSheaveBlock" in HEAD and "instanceof CraneCableSheaveBlock" in BLOCK,
      "the boom head is a sheave: it links itself to the mast top like any sheave")
check('"crane_boom_head", com.yourname.radaraddon.crane.CraneBoomHeadBlock::new' in MOD, "new block / item IDs")
hm = json.loads((RES / "assets/radaraddon/models/block/crane_boom_head.json").read_text(encoding="utf-8"))
names = [el["name"] for el in hm["elements"]]
check(sum(n.startswith("drum") for n in names) == 3 and {"hood crown", "hood shoulder", "hood lip"} <= set(names)
      and "plate west" in names and "plate east" in names and "end plate" in names
      and sum(n.startswith("socket") for n in names) == 4 and any(n.startswith("bolt") for n in names),
      "boom head model: end plate, side plates, big drum, rounded hood, corner sockets, bolts")
end = [el for el in hm["elements"] if el["name"] == "end plate"][0]
check(end["to"][2] == 16 and end["from"][0] <= 1 and end["to"][0] >= 15 and end["from"][1] <= 1 and end["to"][1] >= 15,
      "end plate fills the back face (z 16) where the inner section meets it (user 11-03: 模型没有链接性)")
pw = [el for el in hm["elements"] if el["name"] == "plate west"][0]
check(pw["from"][1] <= 1 and pw["to"][1] >= 15 and pw["to"][2] >= 15,
      "side plates run to the back face at the inner section's height (14 px section, 1..15)")
socks = [el for el in hm["elements"] if el["name"].startswith("socket")]
check(all(el["to"][2] >= 15 and el["from"][2] >= 11 for el in socks), "chord sockets on the back face, behind the drum")
check(all(-16 <= v <= 32 for el in hm["elements"] for v in el["from"] + el["to"])
      and all(0 <= u <= 16 for el in hm["elements"] for fc in el["faces"].values() for u in fc["uv"]),
      "boom head model inside Minecraft's ranges")
check(not any(el["from"][1] < 9 and el["to"][1] > 3 and el["to"][2] <= -5 for el in hm["elements"]),
      "open below the front of the drum (where the hook rope drops)")
hb = json.loads((RES / "assets/radaraddon/blockstates/crane_boom_head.json").read_text(encoding="utf-8"))
check(len(hb["variants"]) == 8, "boom head blockstate: 4 horizontal facings x hook (BOOM-3)")
for p in ("assets/radaraddon/models/item/crane_boom_head.json", "data/radaraddon/loot_tables/blocks/crane_boom_head.json",
          "data/radaraddon/recipes/crane_boom_head.json"):
    check((RES / p).exists(), "resource " + p)
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    for k in ("block.radaraddon.crane_boom_head", "radaraddon.crane_boom_head.tooltip"):
        check(k in d, f"{lang} {k}")
check((ROOT / "docs/ai/previews/telescopic-boom/telescopic-boom-head.png").exists(), "boom head preview")

print(f"test_crane_cable: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
