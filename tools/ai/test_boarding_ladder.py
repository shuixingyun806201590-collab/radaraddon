"""Boarding ladder (BL-1, user 10-26): collision cells, rig and wiring.

1. The rig (BoardingLadderGeometry.rig, what the renderer draws) matches the art's own pose(h) (art/boarding-ladder-20261026
   build.py, golden numbers below taken from it): stage slides, stay swing, and the stay sleeves' world pivots once applied
   the way VehicleNode applies them to the converted mesh (vehicle_models/boarding_ladder.json).
2. The collision cells are walkable at every height 1-3: each rise (cart -> entrance -> 7 treads -> deck) is under the 0.6
   step, no tread is out of reach of the one below, the deck top is the platform height, the rails stand on the deck sides
   leaving room for a player; each cell sits on the art's tread it stands for.
3. World boxes: facing maps the model's +X to (-sin yaw, 0, cos yaw); a turned cell's box holds its turned corners.
4. Clicks: half-block steps wrap 3 -> 1; the dock probe tries 1-3 highest first and only takes a sill near the candidate.
5. Wiring (source contract): ids, registration, renderer, lang, item model/texture, multipart parts (in LadderPartIndex
   since BL-4, not Forge's global part table), no lambdas on the render path, shulker-style carry, save keys.
Run: python tools/ai/test_boarding_ladder.py
"""
import base64, json, math, re, subprocess, sys, tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_contest_mlrs import java_tools  # noqa: E402

REPO = Path(__file__).resolve().parents[2]
PKG = REPO / "src/main/java/com/yourname/radaraddon/vehicle/ladder"
RES = REPO / "src/main/resources/assets/radaraddon"
FAILS = []
# build.py pose(h) of art/boarding-ladder-20261026@0d3d1995 (stage translation, stay rotation about Z, sleeve translations)
GOLDEN = json.loads(r"""{"1":{"stage_1/translation":[0.0,0.0,0.0],"stage_2/translation":[0.0,0.0,0.0],"stage_3/translation":[0.0,0.0,0.0],"stage_4/translation":[0.0,0.0,0.0],"stage_5/translation":[0.0,0.0,0.0],"stage_6/translation":[0.0,0.0,0.0],"stage_7/translation":[0.0,0.0,0.0],"stage_8/translation":[0.0,0.0,0.0],"stay_-1/rotation":[0.0,0.0,1.207154127],"stay_mid_-1/translation":[0.0,0.190705116,0.0],"stay_inner_-1/translation":[0.0,0.381410232,0.0],"stay_1/rotation":[0.0,0.0,1.207154127],"stay_mid_1/translation":[0.0,0.190705116,0.0],"stay_inner_1/translation":[0.0,0.381410232,0.0]},"1.25":{"stage_1/translation":[0.015625,0.03125,0.0],"stage_2/translation":[0.03125,0.0625,0.0],"stage_3/translation":[0.046875,0.09375,0.0],"stage_4/translation":[0.0625,0.125,0.0],"stage_5/translation":[0.078125,0.15625,0.0],"stage_6/translation":[0.09375,0.1875,0.0],"stage_7/translation":[0.109375,0.21875,0.0],"stage_8/translation":[0.125,0.25,0.0],"stay_-1/rotation":[0.0,0.0,0.995371676],"stay_mid_-1/translation":[0.0,0.191532312,0.0],"stay_inner_-1/translation":[0.0,0.383064624,0.0],"stay_1/rotation":[0.0,0.0,0.995371676],"stay_mid_1/translation":[0.0,0.191532312,0.0],"stay_inner_1/translation":[0.0,0.383064624,0.0]},"1.5":{"stage_1/translation":[0.03125,0.0625,0.0],"stage_2/translation":[0.0625,0.125,0.0],"stage_3/translation":[0.09375,0.1875,0.0],"stage_4/translation":[0.125,0.25,0.0],"stage_5/translation":[0.15625,0.3125,0.0],"stage_6/translation":[0.1875,0.375,0.0],"stage_7/translation":[0.21875,0.4375,0.0],"stage_8/translation":[0.25,0.5,0.0],"stay_-1/rotation":[0.0,0.0,0.793070647],"stay_mid_-1/translation":[0.0,0.221217223,0.0],"stay_inner_-1/translation":[0.0,0.442434447,0.0],"stay_1/rotation":[0.0,0.0,0.793070647],"stay_mid_1/translation":[0.0,0.221217223,0.0],"stay_inner_1/translation":[0.0,0.442434447,0.0]},"2":{"stage_1/translation":[0.0625,0.125,0.0],"stage_2/translation":[0.125,0.25,0.0],"stage_3/translation":[0.1875,0.375,0.0],"stage_4/translation":[0.25,0.5,0.0],"stage_5/translation":[0.3125,0.625,0.0],"stage_6/translation":[0.375,0.75,0.0],"stage_7/translation":[0.4375,0.875,0.0],"stage_8/translation":[0.5,1.0,0.0],"stay_-1/rotation":[0.0,0.0,0.463647609],"stay_mid_-1/translation":[0.0,0.351754982,0.0],"stay_inner_-1/translation":[0.0,0.703509963,0.0],"stay_1/rotation":[0.0,0.0,0.463647609],"stay_mid_1/translation":[0.0,0.351754982,0.0],"stay_inner_1/translation":[0.0,0.703509963,0.0]},"2.5":{"stage_1/translation":[0.09375,0.1875,0.0],"stage_2/translation":[0.1875,0.375,0.0],"stage_3/translation":[0.28125,0.5625,0.0],"stage_4/translation":[0.375,0.75,0.0],"stage_5/translation":[0.46875,0.9375,0.0],"stage_6/translation":[0.5625,1.125,0.0],"stage_7/translation":[0.65625,1.3125,0.0],"stage_8/translation":[0.75,1.5,0.0],"stay_-1/rotation":[0.0,0.0,0.241392307],"stay_mid_-1/translation":[0.0,0.544411775,0.0],"stay_inner_-1/translation":[0.0,1.088823551,0.0],"stay_1/rotation":[0.0,0.0,0.241392307],"stay_mid_1/translation":[0.0,0.544411775,0.0],"stay_inner_1/translation":[0.0,1.088823551,0.0]},"2.75":{"stage_1/translation":[0.109375,0.21875,0.0],"stage_2/translation":[0.21875,0.4375,0.0],"stage_3/translation":[0.328125,0.65625,0.0],"stage_4/translation":[0.4375,0.875,0.0],"stage_5/translation":[0.546875,1.09375,0.0],"stage_6/translation":[0.65625,1.3125,0.0],"stage_7/translation":[0.765625,1.53125,0.0],"stage_8/translation":[0.875,1.75,0.0],"stay_-1/rotation":[0.0,0.0,0.160762741],"stay_mid_-1/translation":[0.0,0.654499889,0.0],"stay_inner_-1/translation":[0.0,1.308999778,0.0],"stay_1/rotation":[0.0,0.0,0.160762741],"stay_mid_1/translation":[0.0,0.654499889,0.0],"stay_inner_1/translation":[0.0,1.308999778,0.0]},"3":{"stage_1/translation":[0.125,0.25,0.0],"stage_2/translation":[0.25,0.5,0.0],"stage_3/translation":[0.375,0.75,0.0],"stage_4/translation":[0.5,1.0,0.0],"stage_5/translation":[0.625,1.25,0.0],"stage_6/translation":[0.75,1.5,0.0],"stage_7/translation":[0.875,1.75,0.0],"stage_8/translation":[1.0,2.0,0.0],"stay_-1/rotation":[0.0,0.0,0.094856177],"stay_mid_-1/translation":[0.0,0.770576983,0.0],"stay_inner_-1/translation":[0.0,1.541153965,0.0],"stay_1/rotation":[0.0,0.0,0.094856177],"stay_mid_1/translation":[0.0,0.770576983,0.0],"stay_inner_1/translation":[0.0,1.541153965,0.0]}}""")


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


HARNESS = r"""
import com.yourname.radaraddon.vehicle.ladder.BoardingLadderGeometry;
public class LadderHarness {
    static String a(double[] v) { StringBuilder b = new StringBuilder("["); for (int i = 0; i < v.length; i++) { if (i > 0) b.append(','); b.append(v[i]); } return b.append(']').toString(); }
    static String a(float[] v) { StringBuilder b = new StringBuilder("["); for (int i = 0; i < v.length; i++) { if (i > 0) b.append(','); b.append(v[i]); } return b.append(']').toString(); }
    public static void main(String[] x) {
        StringBuilder o = new StringBuilder("{\"rig\":{");
        double[] hs = {1, 1.25, 1.5, 2, 2.5, 2.75, 3};
        for (int i = 0; i < hs.length; i++) { if (i > 0) o.append(','); o.append('"').append(hs[i]).append("\":").append(a(BoardingLadderGeometry.rig(hs[i], 0, 0))); }
        o.append("},\"stay\":{");
        for (int i = 0; i < hs.length; i++) { if (i > 0) o.append(','); o.append('"').append(hs[i]).append("\":").append(a(BoardingLadderGeometry.stay(hs[i]))); }
        o.append("},\"cells\":{");
        for (int k = 0; k <= 40; k++) { double h = 1 + k * .05; if (k > 0) o.append(','); o.append('"').append(k).append("\":["); double[][] c = BoardingLadderGeometry.cells(h); for (int i = 0; i < c.length; i++) { if (i > 0) o.append(','); o.append(a(c[i])); } o.append(']'); }
        o.append("},\"names\":[");
        for (int i = 0; i < BoardingLadderGeometry.RIG.length; i++) { if (i > 0) o.append(','); o.append('"').append(BoardingLadderGeometry.RIG[i]).append('"'); }
        o.append("],\"boxes\":[");
        double[] cell = {.5, 1, .2, .25, .1, .3, 1};
        double[] yaws = {0, 90, 180, -90, 33, 211.5};
        for (int i = 0; i < yaws.length; i++) { if (i > 0) o.append(','); o.append(a(BoardingLadderGeometry.worldBox(cell, 10, 64, -5, yaws[i]))); }
        o.append("],\"fwd\":[");
        for (int i = 0; i < yaws.length; i++) { if (i > 0) o.append(','); o.append(a(BoardingLadderGeometry.world(1, 0, 0, 0, 0, 0, yaws[i]))); }
        o.append("],\"steps\":[");
        double t = 1; for (int i = 0; i < 6; i++) { if (i > 0) o.append(','); t = BoardingLadderGeometry.nextStep(t); o.append(t); }
        o.append("],\"probe\":").append(a(BoardingLadderGeometry.probeHeights()));
        o.append(",\"dock\":[").append(BoardingLadderGeometry.dockHeight(2, 2.2)).append(',').append(BoardingLadderGeometry.dockHeight(2, 2.4)).append(',').append(BoardingLadderGeometry.dockHeight(3, 3.25)).append(',').append(BoardingLadderGeometry.dockHeight(1, .8)).append(']');
        o.append(",\"front\":[").append(BoardingLadderGeometry.frontX(1)).append(',').append(BoardingLadderGeometry.frontX(3)).append(']');
        o.append(",\"grip\":[");
        for (int i = -1; i <= BoardingLadderGeometry.CELLS; i++) { if (i > -1) o.append(','); o.append(BoardingLadderGeometry.grip(i)); }
        o.append("],\"gap\":").append(BoardingLadderGeometry.CLICK_GAP);
        o.append(",\"cellsN\":").append(BoardingLadderGeometry.CELLS);
        // BL-3: the server's cells against the client's, after the vanilla wire (yaw byte floor(y*256/360) -> b*360/256;
        // position VecDeltaCodec round(v*4096)/4096), with and without the server keeping its pose on that grid
        java.util.Random r = new java.util.Random(27);
        double worstNet = 0, worstRaw = 0;
        for (int n = 0; n < 4000; n++) {
            float yaw = (float) (r.nextDouble() * 720 - 360);
            double px = r.nextDouble() * 60000 - 30000, py = 60 + r.nextDouble() * 40, pz = r.nextDouble() * 60000 - 30000, h = 1 + r.nextDouble() * 2;
            double[][] c = BoardingLadderGeometry.cells(h);
            for (int mode = 0; mode < 2; mode++) {
                float ys = mode == 0 ? BoardingLadderGeometry.netYaw(yaw) : yaw;
                double xs = mode == 0 ? BoardingLadderGeometry.netPos(px, false) : px, yS = mode == 0 ? BoardingLadderGeometry.netPos(py, true) : py,
                        zs = mode == 0 ? BoardingLadderGeometry.netPos(pz, false) : pz;
                float yc = (float) (((byte) (int) Math.floor(ys * 256.0F / 360.0F)) * 360) / 256.0F;
                double xc = Math.round(xs * 4096.0) / 4096.0, ycY = Math.round(yS * 4096.0) / 4096.0, zc = Math.round(zs * 4096.0) / 4096.0;
                for (double[] cc : c) {
                    double[] a = BoardingLadderGeometry.worldBox(cc, xs, yS, zs, ys), b = BoardingLadderGeometry.worldBox(cc, xc, ycY, zc, yc);
                    for (int k = 0; k < 6; k++) {
                        double d = Math.abs(a[k] - b[k]);
                        if (mode == 0) worstNet = Math.max(worstNet, d); else worstRaw = Math.max(worstRaw, d);
                    }
                }
            }
        }
        o.append(",\"netWorst\":").append(worstNet).append(",\"rawWorst\":").append(worstRaw);
        o.append(",\"netYaw\":[").append(BoardingLadderGeometry.netYaw(37.3f)).append(',').append(BoardingLadderGeometry.netYaw(179.9f)).append(',').append(BoardingLadderGeometry.netYaw(-540f)).append(']');
        o.append(",\"netUp\":[").append(BoardingLadderGeometry.netPos(64.0, true)).append(',').append(BoardingLadderGeometry.netPos(64.00001, true)).append(']').append('}');
        System.out.println(o);
    }
}
"""


def node_map(nodes, out=None):
    out = {} if out is None else out
    for n in nodes:
        out[n["name"]] = n
        node_map(n["children"], out)
    return out


def verts(n):
    raw = base64.b64decode(n["t"])
    return [[int.from_bytes(raw[i + k * 2:i + k * 2 + 2], "little", signed=True) / 1024 for k in range(3)] for i in range(0, len(raw), 13)]


def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="ladder-") as d:
        (Path(d) / "LadderHarness.java").write_text(HARNESS, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", d, str(PKG / "BoardingLadderGeometry.java"), str(Path(d) / "LadderHarness.java")], check=True)
        out = json.loads(subprocess.run([java, "-cp", d, "LadderHarness"], check=True, capture_output=True, text=True).stdout)

    # ---- 1. the rig against the art's pose(h) ----
    names = out["names"]
    worst = 0.0
    for hs, g in GOLDEN.items():
        rig = out["rig"][str(float(hs))]
        for i in range(1, 9):
            t = g["stage_%d/translation" % i]
            j = names.index("stage_%d" % i)
            worst = max(worst, abs(rig[4 * j] - t[0]), abs(rig[4 * j + 1] - t[1]), abs(rig[4 * j + 2] - t[2]))
        rest = GOLDEN["1"]["stay_1/rotation"][2]
        for s in ("-1", "1"):
            j = names.index("stay_" + s)
            worst = max(worst, abs(math.radians(rig[4 * j + 3]) - (g["stay_%s/rotation" % s][2] - rest)))
    check(worst < 1e-5, "stage slides and stay swing match the art's pose(h) at 7 heights (worst %.2g)" % worst)

    mesh = json.loads((RES / "vehicle_models/boarding_ladder.json").read_text(encoding="utf-8"))
    nm = node_map(mesh["nodes"])
    check(all(n in nm for n in names), "every rigged node is in the converted mesh (%d)" % len(names))
    # the sleeves' pivots once the rig is applied as VehicleNode does (inside the stay's turn) vs the art: a + Rz(phi)(0, run, 0)
    worst = 0.0
    for hs, g in GOLDEN.items():
        rig = out["rig"][str(float(hs))]
        for s in ("-1", "1"):
            stay = nm["stay_" + s]
            a = stay["p"]
            j = names.index("stay_" + s)
            ang = math.radians(rig[4 * j + 3])
            for sub, key in (("stay_mid_", "stay_mid_%s/translation"), ("stay_inner_", "stay_inner_%s/translation")):
                n = nm[sub + s]
                k = names.index(sub + s)
                p = [n["p"][0] + rig[4 * k] - a[0], n["p"][1] + rig[4 * k + 1] - a[1]]
                got = [a[0] + p[0] * math.cos(ang) - p[1] * math.sin(ang), a[1] + p[0] * math.sin(ang) + p[1] * math.cos(ang)]
                phi, run = g["stay_%s/rotation" % s][2], g[key % s][1]
                want = [a[0] - math.sin(phi) * run, a[1] + math.cos(phi) * run]
                worst = max(worst, abs(got[0] - want[0]), abs(got[1] - want[1]))
    check(worst < 1e-3, "stay sleeves slide out along the swung stay exactly as the art's rig (worst %.2g block)" % worst)

    # ---- 2. walkable at every height ----
    bad, worst_rise, worst_gap = [], 0.0, -9.0
    for k, cells in out["cells"].items():
        h = 1 + int(k) * .05
        if len(cells) != out["cellsN"] or any(not all(map(math.isfinite, c)) for c in cells):
            bad.append("count/finite %s" % k)
        cart = cells[:15]
        ent = cells[15:19]
        treads = [cells[19 + 4 * i:23 + 4 * i] for i in range(7)]
        deck = cells[47:55]
        rails = cells[55:61]
        walk = [ent] + treads + [deck[:4], deck[4:]]
        tops = [max(c[1] + c[5] for c in cart)] + [max(c[1] + c[5] for c in s) for s in walk]
        rises = [b - a for a, b in zip(tops, tops[1:])]
        worst_rise = max(worst_rise, max(rises))
        if min(rises) < -1e-9 or max(rises) > .6:
            bad.append("rise %s %s" % (k, rises))
        for a_, b_ in zip(walk, walk[1:]):
            gap = min(c[0] - c[3] for c in b_) - max(c[0] + c[3] for c in a_)
            worst_gap = max(worst_gap, gap)
        if abs(max(c[1] + c[5] for c in deck) - h) > 1e-9:
            bad.append("deck %s" % k)
        if any(abs(r[1] - h) > 1e-9 or r[5] < .7 for r in rails):
            bad.append("rail %s" % k)
        inner = min(abs(r[2]) - r[4] for r in rails)
        if 2 * inner < .7:
            bad.append("rail width %s" % k)
        for r in rails:   # the rails run along the deck's length
            if not (min(c[0] - c[3] for c in deck) - 1e-9 <= r[0] - r[3] and r[0] + r[3] <= max(c[0] + c[3] for c in deck) + 1e-9):
                bad.append("rail along %s" % k)
    check(not bad, "41 heights: cells finite, deck top = platform height, rails on the deck sides with >= 0.7 between them " + str(bad[:3]))
    check(worst_rise <= .6, "every rise from the ground side up is under the 0.6 step (worst %.3f)" % worst_rise)
    check(worst_gap < .3, "no tread is out of reach of the one below (worst gap %.3f < half a player)" % worst_gap)
    # each tread cell sits on the art's tread at rest (stage_i vertices at the tread top, in the cell's x span)
    rest = out["cells"]["0"]
    ok = True
    for i in range(1, 8):
        top = .5 + i / 16
        vs = [v for v in verts(nm["stage_%d" % i]) if abs(v[1] - top) < 2e-3]
        c = rest[19 + 4 * (i - 1)]
        if not vs or not any(c[0] - c[3] - .01 <= v[0] <= c[0] + c[3] + .01 for v in vs):
            ok = False
    tops = [round(v[1], 4) for v in verts(nm["stage_8"]) if .9 < v[1] < 1.2]
    deck_top = max(set(tops), key=tops.count)   # the deck surface (the side sleeve tops stand 0.035 proud at its rear corners)
    check(ok and abs(deck_top - 1.0) < 2e-3, "tread cells lie on the art's treads; the art's deck top at rest is 1.0 (%.4f)" % deck_top)

    # ---- 3. world boxes ----
    fwd = out["fwd"]
    yaws = [0, 90, 180, -90, 33, 211.5]
    check(all(abs(f[0] + math.sin(math.radians(y))) < 1e-9 and abs(f[2] - math.cos(math.radians(y))) < 1e-9 for f, y in zip(fwd, yaws)),
          "model +X is the entity's facing (-sin yaw, 0, cos yaw) at every heading")
    ok = True
    cell = [.5, 1, .2, .25, .1, .3, 1]
    for box, y in zip(out["boxes"], yaws):
        t = math.radians(-(y + 90))
        for sx in (-1, 1):
            for sz in (-1, 1):
                ax, az = cell[0] + sx * cell[3], cell[2] + sz * cell[4]
                wx, wz = 10 + ax * math.cos(t) + az * math.sin(t), -5 - ax * math.sin(t) + az * math.cos(t)
                if not (box[0] - 1e-9 <= wx <= box[3] + 1e-9 and box[2] - 1e-9 <= wz <= box[5] + 1e-9):
                    ok = False
        if abs(box[1] - 65) > 1e-9 or abs(box[4] - 65.3) > 1e-9:
            ok = False
    check(ok, "a turned cell's world box holds its turned corners and keeps its height")

    # ---- 4. clicks ----
    check(out["steps"] == [1.5, 2.0, 2.5, 3.0, 1.0, 1.5], "plain clicks step half a block up and wrap from 3 back to 1")
    check(len(out["probe"]) == 17 and out["probe"][0] == 3 and out["probe"][-1] == 1 and out["probe"] == sorted(out["probe"], reverse=True), "dock probe tries 3 down to 1 in 1/8 steps, highest first")
    dock = out["dock"]
    check(abs(dock[0] - 2.2) < 1e-9 and math.isnan(dock[1]) and dock[2] == 3 and dock[3] == 1, "a sill docks only near its candidate; one a little above 3 (or below 1) docks at the end")
    check(abs(out["front"][0] + .0625) < 1e-9 and abs(out["front"][1] - .9375) < 1e-9, "the deck's front edge runs forward 1 block as it rises 2")

    # ---- BL-3 (user 10-27 "稍微蹭到两侧就会让视角抽搐 或者玩家位置回弹"): server and client cells identical ----
    check(out["netWorst"] == 0.0, "pose kept on the wire grid: client cells equal the server's exactly (4000 random poses)")
    check(out["rawWorst"] > 1e-3, "old: a free yaw/position leaves the cells up to %.4f block apart (> the 1e-5 move-check tolerance)" % out["rawWorst"])
    ny = out["netYaw"]
    check(abs(ny[0] - 37.96875) < 1e-6 and ny[1] == -180.0 and ny[2] == -180.0, "yaw snaps to 1/256 turns in [-180, 180) (one byte on the wire)")
    check(out["netUp"][0] == 64.0 and out["netUp"][1] > 64.00001 and out["netUp"][1] - 64 < 1 / 4096 + 1e-12, "y rounds up onto the grid (never into the ground)")

    # ---- 5. wiring ----
    src = {p.name: p.read_text(encoding="utf-8") for p in PKG.rglob("*.java")}
    ent, part, geo, rnd = src["BoardingLadderEntity.java"], src["BoardingLadderPart.java"], src["BoardingLadderGeometry.java"], src["BoardingLadderRenderer.java"]
    reg = src["BoardingLadderRegistry.java"]
    mod = (REPO / "src/main/java/com/yourname/radaraddon/RadarAddonMod.java").read_text(encoding="utf-8")
    check('register("boarding_ladder"' in reg and reg.count('register("boarding_ladder"') == 2 and "BoardingLadderRegistry.register(bus);" in mod, "entity and item 'boarding_ladder' (new ids only) registered from the mod constructor")
    # BL-4 (spark k4o903l3G9): still Forge PartEntity parts with reserved ids, but no longer in Forge's global part table
    # (every Level.getEntities walked it whole): the tracking callbacks hand ladders to LadderPartIndex, which serves the
    # queries and getEntityOrPart (details: test_ladder_part_index.py).
    mixin = REPO / "src/main/java/com/yourname/radaraddon/mixin"
    cbs = [(mixin / "MixinServerLevelCallbacksLadderParts.java"), (mixin / "client/MixinClientLevelCallbacksLadderParts.java")]
    check("extends PartEntity<BoardingLadderEntity>" in part and "canBeCollidedWith() { return true; }" in part and "isMultipartEntity() { return true; }" in ent
          and "parts[i].setId(id + i + 1)" in ent and "ENTITY_COUNTER.getAndAdd(parts.length + 1)" in ent
          and all(f.is_file() and "LadderPartIndex.trackStart(entity)" in f.read_text(encoding="utf-8") for f in cbs)
          and "LadderPartIndex.java" in src and "partBounds = all;" in ent,
          "multipart: solid PartEntity parts with ids reserved after the ladder's on both sides, kept in LadderPartIndex (not Forge's global table, BL-4)")
    check("MoverType.SHULKER" in ent and "e.move(MoverType.SHULKER, d)" in ent, "whoever stands on a moving cell is carried with it")
    check("WorldShipRayClip.clip(" in ent and "probeHeights()" in ent, "docking looks for a sill in the world or on a VS ship")
    check('findField(ServerGamePacketListenerImpl.class, "f_9737_")' in ent and "if (e instanceof ServerPlayer sp) ground(sp);" in ent,
          "a player standing on the deck is grounded for the dedicated server's fly kick (aboveGroundTickCount, SRG f_9737_)")
    check('putFloat("Height"' in ent and 'putFloat("Target"' in ent, "saves Height and Target")
    sm = ent[ent.index("private void serverMove()"):ent.index("void snapToNet()")]
    check(sm.rstrip().endswith("snapToNet();\n    }") or "snapToNet();\n    }" in sm, "the server snaps its pose to the wire grid after every move")
    item = src["BoardingLadderItem.java"]
    check("BoardingLadderGeometry.netYaw(yaw)" in item and "BoardingLadderGeometry.netPos(at.x, false)" in item, "placement starts on the grid (the add packet carries it)")
    cm = ent[ent.index("private void clientMove()"):ent.index("public void lerpTo(")]
    check("if (lerpSteps == 1)" in cm and "setPos(lerpX, lerpY, lerpZ);" in cm and "setYRot((float) lerpYaw);" in cm, "the client's last lerp step lands exactly on the server pose")
    # ---- BL-2 (user 10-26 "松手右键判定有问题 总是和调节高度冲突") ----
    cells1 = out["cells"]["0"]
    grip = out["grip"]
    check(grip[0] is False and grip[-1] is False and [i for i, g in enumerate(grip[1:-1]) if g] == list(range(19))
          and all(c[6] == 0 for c in cells1[:15]) and all(c[6] == 1 and c[1] + c[5] < .6 for c in cells1[15:19]),
          "grab cells = cart 0-14 + the entrance tread on it 15-18 (what a pusher behind it sees), not the treads above")
    check(4 < out["gap"] <= 12, "held use key (repeats every 4 ticks) counts once: CLICK_GAP %d ticks" % out["gap"])
    body = re.sub(r"/\*.*?\*/|//[^\n]*", "", ent, flags=re.S)
    ip = body[body.index("InteractionResult interactPart("):body.index("private void togglePush(")]
    gap_at, push_at, kind_at = ip.find("BoardingLadderGeometry.CLICK_GAP"), ip.find("pusher.equals(player.getUUID())"), ip.find("BoardingLadderGeometry.grip(part.index)")
    check(0 < gap_at < push_at < kind_at and "letGo(player)" in ip[push_at:kind_at] and "part.kind == BoardingLadderGeometry.CART" not in ip,
          "click order: repeat filter, then the pusher lets go from any part, then grab / height by cell")
    check("pusher.equals(player.getUUID())" not in body[body.index("private void togglePush("):body.index("private void letGo(")], "togglePush only takes hold (letting go is handled first)")
    for name in ("BoardingLadderRenderer.java", "BoardingLadderGeometry.java", "BoardingLadderEntity.java", "BoardingLadderPart.java"):
        code = re.sub(r"/\*.*?\*/|//[^\n]*", "", src[name], flags=re.S)
        check("->" not in code and not re.search(r"new [\w.<>]+\([^)]*\)\s*\{", code), name + ": no lambdas or anonymous classes (tick/render path)")
    check("registerEntityRenderer(BoardingLadderRegistry.LADDER.get(), BoardingLadderRenderer::new)" in src["BoardingLadderClient.java"], "renderer registered on the client")
    check("BoardingLadderGeometry.rig(h, feet, wheel)" in rnd and "Axis.YP.rotationDegrees(-(yaw + 90))" in rnd, "renderer poses the art with the same geometry and heading as the cells")
    lang = {f: json.loads((RES / ("lang/%s.json" % f)).read_text(encoding="utf-8")) for f in ("en_us", "zh_cn")}
    check(all(k in lang[f] for f in lang for k in ("item.radaraddon.boarding_ladder", "entity.radaraddon.boarding_ladder", "item.radaraddon.boarding_ladder.tip1")), "names and tips in both languages")
    check((RES / "models/item/boarding_ladder.json").is_file() and (RES / "textures/item/boarding_ladder.png").is_file() and (RES / "textures/vehicle/boarding_ladder.png").is_file(), "item model, icon and the art's texture")
    print("ALL PASS" if not FAILS else "FAILED: %d" % len(FAILS))
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()
