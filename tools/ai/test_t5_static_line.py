#!/usr/bin/env python3
"""PC-6 (docs/ai/tasks/2026-11-14-pc6-t5-static-line.md): the round parachute as the 101st's T-5 - worn in the chest slot,
the static line hooked to a cable that opens it, the jump light and commands, the landing roll.
  A1-A6  the pure maths through javac: RoundShape.t5Clock / shock / trail / the 28-gore overloads,
         ParachuteShape.landingRoll, StaticLineMath (open / unhook / snap / commands / sag);
  A7     T5PackModel's boxes (parsed from the source): one connected piece with the body and legs, no two boxes sharing a
         face plane that shows (the player's own jacket / trouser layers counted), the red handle on the wearer's right,
         the reserve in front, the pack behind; each box's texture unwrap inside one flat tile of t5_pack.png;
  A8     the cable and jump light models (zfight clean), the lamps' colours, the lit lens full bright;
  A9     source rules (top-level classes, the channel, the server checks, nothing saved, cleanup, loaded chunks only,
         isLiveMinecraftLevel, no empty catch, the paired pose stack, pins kept);
  A10    the old tests and the demo build (skipped with --quick);
  A11    mutants: each must break a check.
Every changed Java file is also parsed (javac, no Minecraft jars here: syntax only).
Run: python tools/ai/test_t5_static_line.py [--quick]
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources/assets/radaraddon"
DATA = ROOT / "src/main/resources/data/radaraddon"
sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib  # noqa: E402
from gen_t5_static_line_art import TILES, LANG  # noqa: E402

PURE = ["parachute/RoundShape.java", "parachute/ParachuteShape.java", "parachute/StaticLineMath.java", "parachute/ParachuteMath.java"]
NEW = ["parachute/StaticLineMath.java", "parachute/ParachuteNetwork.java", "parachute/ParachutePullPacket.java", "parachute/ParachutePacks.java",
       "parachute/StaticLineHook.java", "parachute/StaticLineTrail.java", "parachute/StaticLineRef.java", "parachute/StaticLineCableBlock.java",
       "parachute/StaticLineCableBlockEntity.java", "parachute/StaticLineHooks.java", "parachute/StaticLineEvents.java", "parachute/JumpLightBlock.java",
       "client/StaticLineClient.java", "client/LandingRoll.java", "client/LandingRollRender.java", "client/ParachuteKeys.java",
       "client/ParachuteClientEvents.java", "client/T5PackModel.java", "client/T5PackLayer.java", "client/StaticLineCableRenderer.java"]
CHANGED = ["parachute/RoundShape.java", "parachute/ParachuteShape.java", "parachute/ParachuteItem.java", "parachute/ParachuteEntity.java",
           "parachute/ParachuteRegistry.java", "client/RoundCanopyDraw.java", "client/ParachuteRenderer.java", "client/ParachutePose.java",
           "client/ParachuteClientSetup.java", "RadarAddonMod.java"]
ALL = sorted(set(NEW + CHANGED + PURE))


def read_all():
    return {k: (J / k).read_text(encoding="utf-8") for k in ALL}


def javac():
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    return jc, jv


HARNESS = r'''
import com.yourname.radaraddon.parachute.*;
public class T5Harness {
  static void ok(boolean c, String n) { System.out.println((c ? "ok   " : "FAIL ") + n); }
  static int cmd(long t, int l) { return StaticLineMath.command(t, l); }
  public static void main(String[] a) {
    // A1 the T-5 clock
    ok(RoundShape.t5Clock(0) == 0 && Math.abs(RoundShape.t5Clock(3) - 6) < 1e-9 && Math.abs(RoundShape.t5Clock(6) - 9) < 1e-9
        && Math.abs(RoundShape.t5Clock(18) - 26) < 1e-9 && Math.abs(RoundShape.t5Clock(30) - 38) < 1e-9 && RoundShape.t5Clock(-2) == -2, "A1 t5Clock nodes");
    boolean cont = true, mono = true; double worst = 0;
    for (double t = -1; t < 40; t += 0.01) { double d = RoundShape.t5Clock(t + 0.01) - RoundShape.t5Clock(t); worst = Math.max(worst, Math.abs(d)); if (Math.abs(d) >= 0.05) cont = false; if (d < -1e-12) mono = false; }
    ok(cont && mono, "A1 t5Clock continuous, increasing (worst step " + worst + ")");
    double q = (RoundShape.t5Clock(6) - RoundShape.INFLATE_FROM) / RoundShape.STREAM_TICKS;
    ok(q >= 1 - 1e-9, "A1 the streamer drawn out by t=6: " + q);
    ok(Math.abs(RoundShape.t5Clock(RoundShape.T5_FULL) - RoundShape.FULL_TICKS) < 1e-9, "A1 T5_FULL is when the shape is full");
    // A2 the opening shock
    double peak = 0; for (double t = 0; t < 60; t += 0.05) peak = Math.max(peak, RoundShape.shock(t));
    double tail = 0; for (double t = 300; t < 600; t += 0.5) tail = Math.max(tail, Math.abs(RoundShape.shock(t)));
    ok(RoundShape.shock(0) == 0 && RoundShape.shock(-5) == 0 && peak >= 10 && peak <= 11 && tail < 0.5, "A2 shock: first peak " + peak + ", after 300 " + tail);
    // A3 streaming behind
    double[] still = RoundShape.trail(0, 0, 0.25, -1), fast = RoundShape.trail(1, 0, 0.25, -1), left = RoundShape.trail(0, 0.5, 0.25, -1);
    double[] steady = RoundShape.trail(0.06, 0, 0.25, 10), steady2 = RoundShape.trail(0.13, 0.05, 0.25, 40), wild = RoundShape.trail(100, -100, 0, -1);
    double[] nan = RoundShape.trail(Double.NaN, 0, 0.25, -1), nan2 = RoundShape.trail(0, 0, 0.25, Double.NaN);
    ok(Math.abs(still[0]) < 1e-9 && Math.abs(still[1]) < 1e-9, "A3 hanging still: no trail");
    ok(fast[0] < -60, "A3 fast forward, not full: pitch " + fast[0]);
    double[] crown = ParachuteShape.frame(new double[] {0, 1, 0}, fast[0], 0);
    ok(crown[2] < 0, "A3 the crown streams behind him (frame z " + crown[2] + ")");
    double[] lc = ParachuteShape.frame(new double[] {0, 1, 0}, 0, left[1]);
    ok(left[1] < 0 && lc[0] < 0, "A3 moving left: bank " + left[1] + ", crown x " + lc[0]);
    ok(Math.abs(steady[0]) < 1e-9 && Math.abs(steady[1]) < 1e-9 && Math.abs(steady2[0]) < 1e-9 && Math.abs(steady2[1]) < 1e-9, "A3 full 10 ticks on: no trail in a steady drift");
    ok(Math.abs(wild[0]) <= 80 + 1e-9 && Math.abs(wild[1]) <= 80 + 1e-9, "A3 within 80 deg");
    ok(nan[0] == 0 && nan[1] == 0 && nan2[0] == 0 && nan2[1] == 0, "A3 not finite: none");
    // A4 the landing roll
    double[] r0 = ParachuteShape.landingRoll(0), r22 = ParachuteShape.landingRoll(22), r12 = ParachuteShape.landingRoll(12), rn = ParachuteShape.landingRoll(-3);
    ok(r0[0] == 0 && r0[1] == 0 && r22[0] == 0 && r22[1] == 0 && rn[0] == 0 && rn[1] == 0, "A4 nothing at 0, 22, before");
    ok(r12[0] >= 75, "A4 over on the side by 12: " + r12[0]);
    double jr = 0, jl = 0, pr = 0, pl = 0, low = 9, high = -9;
    for (double t = 0; t <= 23; t += 0.25) { double[] r = ParachuteShape.landingRoll(t); if (t > 0) { jr = Math.max(jr, Math.abs(r[0] - pr)); jl = Math.max(jl, Math.abs(r[1] - pl)); } pr = r[0]; pl = r[1];
      if (r[0] >= 79) { double cy = r[2] + r[1] + (0.9 - r[2]) * Math.cos(Math.toRadians(r[0])); low = Math.min(low, cy); high = Math.max(high, cy); } }
    ok(jr < 15 && jl < 0.1, "A4 smooth: " + jr + " deg, " + jl + " a quarter tick");
    ok(low >= 0.2 && high <= 0.45, "A4 lying on his side, not in the ground: centre " + low + ".." + high);
    // A5 the static line rules
    ok(StaticLineMath.opens(5, 4, 0.6, true, false), "A5 out of the door, line out: opens");
    ok(!StaticLineMath.opens(5, 3, 0.6, true, false), "A5 not 4 ticks off the deck yet: no");
    boolean cabin = false; for (int k = 0; k < 12; k++) cabin |= StaticLineMath.opens(5, k, 1.2 * Math.sin(Math.PI * k / 11) * -1, true, false);
    ok(!cabin && !StaticLineMath.opens(5, 6, 0.5, true, false), "A5 a jump in the cabin, a step: no");
    ok(!StaticLineMath.opens(4.5, 6, 2, true, false), "A5 line not run out: no");
    ok(!StaticLineMath.opens(5, 6, 2, false, false), "A5 cannot open (riding, water...): no");
    ok(!StaticLineMath.opens(9, 6, 2, true, true), "A5 standing on the cable's ship: no");
    ok(!StaticLineMath.unhooks(5, true, true) && StaticLineMath.unhooks(5, true, false) && !StaticLineMath.unhooks(5, false, false)
        && StaticLineMath.unhooks(33, false, true) && !StaticLineMath.unhooks(4.4, true, false), "A5 unhooking: not by distance on the cable's ship; far always");
    ok(StaticLineMath.snap(0, 10, -3) == 0 && StaticLineMath.snap(0, 10, 12) == 10 && StaticLineMath.snap(0, 10, 5) == 5 && StaticLineMath.snap(0, 10, Double.NaN) == 0, "A5 snap kept on the cable");
    ok(cmd(0, 0) == 0 && cmd(40, 0) == 1 && cmd(80, 0) == 2 && cmd(120, 0) == -1 && cmd(120, 1) == 3 && cmd(120, 2) == 4 && cmd(0, 2) == 4 && cmd(-5, 0) == 0, "A5 the commands");
    ok(StaticLineMath.sag(-1) == 0 && Math.abs(StaticLineMath.sag(2) - 0.9) < 1e-9, "A5 sag");
    // A6 28 gores for the T-5 only
    ok(RoundShape.T5_GORES == 28 && RoundShape.GORES == 24, "A6 28 gores for the T-5, 24 kept");
    int[] quad = new int[4]; for (int g = 0; g < 28; g++) { int[] q4 = RoundShape.riserOf(28, g); quad[(q4[0] > 0 ? 1 : 0) * 2 + (q4[1] > 0 ? 1 : 0)]++; }
    ok(quad[0] >= 6 && quad[1] >= 6 && quad[2] >= 6 && quad[3] >= 6, "A6 every riser takes 6-8 lines: " + quad[0] + "," + quad[1] + "," + quad[2] + "," + quad[3]);
    boolean same = true;
    for (int g = 0; g < 24; g += 5) for (double s = 0; s <= 1; s += 0.25) { double[] x = RoundShape.place(g, 0.5, s, true, 20, 3, 4, 2, 0.3, 0.2, -1), y = RoundShape.place(24, g, 0.5, s, true, 20, 3, 4, 2, 0.3, 0.2, -1);
      for (int i = 0; i < 3; i++) if (x[i] != y[i]) same = false; }
    ok(same, "A6 the old functions are the 24-gore overloads");
    double r28 = 0; for (int g = 0; g < 28; g++) { double[] p = RoundShape.point(28, g, 0, 1, true, 60, 0, 0); r28 = Math.max(r28, Math.hypot(p[0], p[2])); }
    ok(Math.abs(r28 - RoundShape.SKIRT_R) < 0.3, "A6 the T-5 canopy the same size: skirt " + r28);
    ok(RoundShape.BAND_FROM == 7.0 / 8.0, "A6 the band starts on a grid row");
  }
}
'''


def run_harness(srcs):
    jc, jv = javac()
    with tempfile.TemporaryDirectory(prefix="pc6-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/parachute"
        pk.mkdir(parents=True)
        for rel in PURE:
            (pk / Path(rel).name).write_text(srcs[rel], encoding="utf-8")
        (t / "src/T5Harness.java").write_text(HARNESS, encoding="utf-8")
        files = [str(p) for p in (t / "src").rglob("*.java")]
        c = subprocess.run([jc, "-d", str(t / "out"), *files], capture_output=True, text=True)
        if c.returncode:
            return {"A0 the pure classes compile": False}, c.stderr[-1500:]
        r = subprocess.run([jv, "-cp", str(t / "out"), "T5Harness"], capture_output=True, text=True, timeout=120)
        out = {}
        for line in r.stdout.splitlines():
            if line.startswith(("ok ", "FAIL ")):
                out[line[5:].split(":")[0].strip()] = line.startswith("ok")
                if line.startswith("FAIL"):
                    print("  " + line)
        out["A0 harness ran"] = r.returncode == 0
        return out, r.stderr[-800:]


PARSER = r'''import com.sun.source.util.JavacTask;
import javax.tools.*;
import java.util.*;
public class ParseOnly {
 public static void main(String[] a) throws Exception {
  JavaCompiler jc=ToolProvider.getSystemJavaCompiler();DiagnosticCollector<JavaFileObject> diag=new DiagnosticCollector<>();
  try(StandardJavaFileManager fm=jc.getStandardFileManager(diag,null,java.nio.charset.StandardCharsets.UTF_8)){
   JavacTask task=(JavacTask)jc.getTask(null,fm,diag,List.of("-proc:none"),null,fm.getJavaFileObjects(a));task.parse();
  }
  int bad=0;for(var d:diag.getDiagnostics())if(d.getKind()==Diagnostic.Kind.ERROR){bad++;System.out.println(d);}
  System.exit(bad==0?0:1);
 }
}'''


def parse_only(paths):
    jc, jv = javac()
    with tempfile.TemporaryDirectory(prefix="pc6-parse-") as tmp:
        t = Path(tmp)
        (t / "ParseOnly.java").write_text(PARSER, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t), str(t / "ParseOnly.java")], capture_output=True, text=True)
        if c.returncode:
            return False, c.stderr
        r = subprocess.run([jv, "-cp", str(t), "ParseOnly", *map(str, paths)], capture_output=True, text=True)
        return r.returncode == 0, (r.stdout + r.stderr)[-1500:]


# ---- A7: the pack model -------------------------------------------------------------------------------------------------

def parse_boxes(src):
    """[(part, x0, y0, z0, x1, y1, z1, u, v, w, h, d)] in body space (legs moved by their pivots)."""
    out = []
    for m in re.finditer(r'addOrReplaceChild\("(\w+)", CubeListBuilder\.create\(\)(.*?)PartPose\.(ZERO|offset\(([^)]*)\))', src, re.S):
        part, chunk, pose, off = m.group(1), m.group(2), m.group(3), m.group(4)
        ox, oy, oz = (float(v.strip().rstrip("F")) for v in off.split(",")) if off else (0.0, 0.0, 0.0)
        for b in re.finditer(r"texOffs\((\d+), (\d+)\)\.addBox\(([^)]*)\)", chunk):
            u, v = int(b.group(1)), int(b.group(2))
            x, y, z, w, h, d = (float(t.strip().rstrip("F")) for t in b.group(3).split(","))
            out.append((part, ox + x, oy + y, oz + z, ox + x + w, oy + y + h, oz + z + d, u, v, w, h, d))
    return out


BODY = ("body", -4, 0, -2, 4, 12, 2)
LEGS = [("lleg", -0.1, 12, -2, 3.9, 24, 2), ("rleg", -3.9, 12, -2, 0.1, 24, 2)]
SKIN = [("jacket", -4.25, -0.25, -2.25, 4.25, 12.25, 2.25), ("lpants", -0.35, 11.75, -2.25, 4.15, 24.25, 2.25),
        ("rpants", -4.15, 11.75, -2.25, 0.35, 24.25, 2.25)]


def touch(a, b, eps=1e-6):
    return all(a[1 + i] <= b[4 + i] + eps and b[1 + i] <= a[4 + i] + eps for i in range(3))


def shared_face(a, b, eps=1e-6):
    """Two boxes with a face on the same plane, the same way out, overlapping in area (they would z-fight)."""
    for i in range(3):
        for side in (0, 3):
            if abs(a[1 + i + side] - b[1 + i + side]) < eps:
                o = [j for j in range(3) if j != i]
                if all(min(a[4 + j], b[4 + j]) - max(a[1 + j], b[1 + j]) > eps for j in o):
                    return True
    return False


def model_checks(src):
    res = {}
    boxes = parse_boxes(src)
    gear = [("g%d" % k,) + b[1:7] for k, b in enumerate(boxes)]
    res["A7 the model parses (boxes)"] = len(boxes) >= 30
    nodes = [BODY] + LEGS + gear
    seen, stack = {0}, [0]
    while stack:
        k = stack.pop()
        for j in range(len(nodes)):
            if j not in seen and touch(nodes[k], nodes[j]):
                seen.add(j)
                stack.append(j)
    loose = [boxes[j - 3] for j in range(3, len(nodes)) if j not in seen]
    res["A7 one piece with the body and legs"] = not loose
    if loose:
        print("  loose:", loose[:4])
    fights = []
    others = [BODY] + LEGS + SKIN
    for i, a in enumerate(gear):
        for b in gear[i + 1:] + others:
            if shared_face(a, b):
                fights.append((boxes[i][:7], b))
    res["A7 no two boxes share a showing face plane"] = not fights
    if fights:
        print("  shared:", fights[:3])
    red = [b for b in boxes if (b[7], b[8]) == (16, 40)]
    res["A7 the red D handle on the wearer's right (-x)"] = bool(red) and all((b[1] + b[4]) / 2 < -5 for b in red)
    reserve = [b for b in boxes if (b[7], b[8]) == (0, 14)]
    res["A7 the reserve in front (-z)"] = bool(reserve) and all((b[3] + b[6]) / 2 < -2 for b in reserve)
    cover = [b for b in boxes if b[0] == "cover" and (b[7], b[8]) == (0, 0)]
    res["A7 the main pack behind (+z)"] = bool(cover) and all((b[3] + b[6]) / 2 > 2 for b in cover)
    bad = []
    for b in boxes:
        u, v, w, h, d = b[7], b[8], b[9], b[10], b[11]
        tile = next((t for t in TILES if t[0] <= u < t[2] and t[1] <= v < t[3]), None)
        if tile is None or u + 2 * (d + w) > tile[2] + 1e-6 or v + d + h > tile[3] + 1e-6:
            bad.append(b)
    res["A7 each box's unwrap inside one flat tile"] = not bad
    if bad:
        print("  off its tile:", bad[:3])
    im = Image.open(RES / "textures/entity/t5_pack.png").convert("RGBA")
    r, g, bl, _ = im.getpixel((20, 44))
    top = sum(1 for x in range(3, 15) for y in range(14, 17) if sum(im.getpixel((x, y))[:3]) < 200)
    res["A7 t5_pack.png: 64x64, the handle red, TOP stencilled"] = im.size == (64, 64) and r > 150 and g < 80 and bl < 80 and top >= 15
    wh = im.getpixel((62, 63))
    res["A7 a plain white corner for the line"] = min(wh[:3]) > 220 and im.getpixel((62, 63)) == im.getpixel((63, 62))
    return res


# ---- A8: block art ------------------------------------------------------------------------------------------------------

def art_checks():
    res = {}
    ok = True
    for n in ("static_line_cable", "jump_light", "jump_light_go"):
        m = json.loads((RES / f"models/block/{n}.json").read_text(encoding="utf-8"))
        ok &= zfight_lib.scan_data(m) in ([], None)
    res["A8 cable and jump light models zfight clean"] = ok
    def centre(name):
        return Image.open(RES / f"textures/block/{name}.png").convert("RGB").getpixel((8, 8))
    rr, rg, rb = centre("jump_light_red_on")
    gr, gg, gb = centre("jump_light_green_on")
    dr = centre("jump_light_red_off")
    res["A8 red lamp red, green lamp green, unlit dim"] = rr > 2 * rg and rr > 2 * rb and gg > 1.5 * gr and gg > 1.5 * gb and sum(dr) < sum((rr, rg, rb)) * 0.5
    off = json.loads((RES / "models/block/jump_light.json").read_text(encoding="utf-8"))
    go = json.loads((RES / "models/block/jump_light_go.json").read_text(encoding="utf-8"))
    def lit(m):
        return [e["name"] for e in m["elements"] for f in e["faces"].values() if "forge_data" in f]
    res["A8 the lit lens full bright: red without power, green with"] = lit(off) == ["red lamp"] and lit(go) == ["green lamp"]
    bs = json.loads((RES / "blockstates/jump_light.json").read_text(encoding="utf-8"))["variants"]
    res["A8 jump light blockstate: 4 facings x go"] = len(bs) == 8 and bs["facing=west,go=true"] == {"model": "radaraddon:block/jump_light_go", "y": 90}
    files = [RES / "blockstates/static_line_cable.json", RES / "models/item/static_line_cable.json", RES / "models/item/jump_light.json",
             DATA / "loot_tables/blocks/static_line_cable.json", DATA / "loot_tables/blocks/jump_light.json",
             DATA / "recipes/static_line_cable.json", DATA / "recipes/jump_light.json", RES / "textures/block/static_line_cable.png"]
    res["A8 blockstates, item models, loot, recipes present"] = all(f.exists() for f in files)
    langs = {n: json.loads((RES / f"lang/{n}.json").read_text(encoding="utf-8")) for n in ("zh_cn", "en_us")}
    res["A8 every new line in zh_cn and en_us"] = all(k in langs[n] for n, d in LANG.items() for k in d)
    return res


# ---- A9: source rules ---------------------------------------------------------------------------------------------------

def body(text, sig):
    i = text.find(sig)
    if i < 0:
        return ""
    j = text.find("\n\t}\n", i)
    return text[i:j if j > 0 else len(text)]


def code(text):
    """The source without its comments (the rules are about the code)."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def source_checks(S):
    S = {k: code(v) for k, v in S.items()}
    res = {}
    bad = []
    for rel in NEW:
        name = Path(rel).stem
        decl = re.findall(r"^(?:public |final |abstract )*(?:class|record|enum|interface) (\w+)", S[rel], re.M)
        if decl != [name]:
            bad.append((rel, decl))
    res["A9 one top-level class a file"] = not bad
    if bad:
        print("  ", bad)
    N, P = S["parachute/ParachuteNetwork.java"], S["parachute/ParachutePullPacket.java"]
    res["A9 radaraddon:parachute protocol 1, one C2S packet"] = ('PROTOCOL = "1"' in N and N.count("registerMessage(") == 1 and "PLAY_TO_SERVER" in N
                                                              and '"radaraddon", "parachute"' in N)
    res["A9 the packet: server thread, ParachutePacks.pull"] = "enqueueWork(" in P and "ParachutePacks.pull(sender, false)" in P
    PP = body(S["parachute/ParachutePacks.java"], "public static ParachuteEntity pull(")
    res["A9 pull checks worn, canDeploy and the cooldown before anything"] = (
        "item.kind() != ParachuteEntity.ROUND" in PP and "!ParachuteItem.canDeploy(player) || player.getCooldowns().isOnCooldown(item)" in PP
        and PP.index("isOnCooldown") < PP.index("ParachuteEntity.deploy(") < PP.index("hurtAndBreak") and "chute.holdCutUntilReleased()" in PP)
    BE = S["parachute/StaticLineCableBlockEntity.java"]
    res["A9 the cable saves nothing new, marks nothing dirty, syncs no deck"] = "saveAdditional" not in BE and "setChanged" not in BE and "deck" not in BE.lower()
    H = S["parachute/StaticLineHooks.java"]
    tk = body(H, "public static void tick(ServerPlayer p) {")
    res["A9 the hook tick: loaded chunk first, his hook re-checked, no ship -> off, FAR"] = (
        "getChunkNow(" in tk and tk.index("getChunkNow(") < tk.index("getBlockEntity(") and "cable.hasHook(p.getUUID())" in tk
        and "VsPhysics.isShipyardBlock(level, ref.cable)" in tk and "StaticLineMath.unhooks(dist, p.onGround(), onCableShip)" in tk)
    res["A9 opening asks canDeploy and the cable's ship"] = "StaticLineMath.opens(dist, ref.airborne, belowDeck, ParachuteItem.canDeploy(p), onCableShip)" in tk
    res["A9 unhook also takes him off the cable (synced)"] = "cable.removeHook(p.getUUID())" in body(H, "public static void unhook(")
    E = S["parachute/StaticLineEvents.java"]
    res["A9 unhooked on logout, death, dimension; cleared on stop"] = all(x in E for x in (
        "PlayerLoggedOutEvent", "LivingDeathEvent", "PlayerChangedDimensionEvent", "ServerStoppingEvent", "StaticLineHooks.clear()"))
    CE = S["client/ParachuteClientEvents.java"]
    res["A9 client state cleared on logout"] = "LoggingOut" in CE and "StaticLineClient.clear();" in CE and "LandingRoll.clear();" in CE
    live = [("parachute/StaticLineCableBlock.java", "public InteractionResult use("), ("parachute/StaticLineCableBlockEntity.java", "public static void serverTick("),
            ("client/StaticLineCableRenderer.java", "public void render("), ("parachute/JumpLightBlock.java", "public void neighborChanged("),
            ("parachute/StaticLineHooks.java", "public static void tick(")]
    res["A9 isLiveMinecraftLevel first"] = all("isLiveMinecraftLevel" in body(S[f], sig) for f, sig in live)
    res["A9 scans read loaded blocks only"] = ("level.isLoaded(at)" in BE and "level.isLoaded(m)" in H and "level.isLoaded(lp)" in H)
    res["A9 no empty catch"] = not any(re.search(r"catch\s*\([^)]*\)\s*\{\s*\}", S[f]) for f in NEW + CHANGED)
    LR = S["client/LandingRollRender.java"]
    res["A9 the roll's pose stack pushed and popped in pairs"] = (LR.count("pushPose()") == 1 and LR.count("popPose()") == 1 and "PUSHED.push(did)" in LR
                                                                  and "PUSHED.poll()" in LR and "mc.screen != null && p == mc.player" in LR)
    PE = S["parachute/ParachuteEntity.java"]
    ca = body(PE, "public boolean cutAway(long gameTime) {")
    res["A9 a static-line opening with sneak held waits for a release"] = (ca.startswith("public boolean cutAway(long gameTime) {\n\t\tif (cutHeld) {")
                                                                          and "cutHeldFrom = level().getGameTime();\n\t\tcutLast = cutHeldFrom;" in body(PE, "public void holdCutUntilReleased() {"))
    res["A9 pins kept: stepRound, the hand-held deploy"] = ("ParachuteMath.stepRound(flight, fwd, strafe, age);" in PE
                                                            and "ParachuteEntity.deploy(level, player, getColor(stack), kind);" in S["parachute/ParachuteItem.java"])
    IT = S["parachute/ParachuteItem.java"]
    res["A9 only the round pack is worn (chest)"] = "return kind == ParachuteEntity.ROUND ? EquipmentSlot.CHEST : null;" in IT
    others = [f for f in (J / "client").glob("*.java") if f.name not in ("RoundCanopyDraw.java", "ParachuteRenderer.java")]
    leaks = [f.name for f in others if re.search(r"drawT5\(|RoundCanopyDraw\.draw\([^;]*,\s*true\)", code(f.read_text(encoding="utf-8")), re.S)]
    RD = S["client/RoundCanopyDraw.java"]
    res["A6 only the paratrooper's canopy draws the T-5 (band, 28 gores)"] = (not leaks and "landed ? RoundShape.drape(collapse) : 0.0, ground, rgb, canopyLight, light, risers, true);" in S["client/ParachuteRenderer.java"]
                                                                            and "if (t5) {\n\t\t\tdrawT5(" in RD
                                                                            and "skin(vc, m, nm, p, outer, rgb, light, -1);" in RD
                                                                            and "light, BAND_RGB);" in RD and "RoundShape.T5_GORES" in RD)
    R = S["client/ParachuteRenderer.java"]
    res["A6 the renderer: t5Clock, trail, shock on the round canopy"] = ("deploy = RoundShape.t5Clock(deploy);" in R and "e.trail(since)" in R
                                                                     and "RoundShape.shock(since)" in R)
    res["A9 channel registered with the others"] = "com.yourname.radaraddon.parachute.ParachuteNetwork.register();" in S["RadarAddonMod.java"]
    CS = S["client/ParachuteClientSetup.java"]
    res["A9 client setup: BER, layer definition, layers, key"] = all(x in CS for x in (
        "STATIC_LINE_CABLE_BE.get(), StaticLineCableRenderer::new", "T5PackModel.LAYER, T5PackModel::createLayer", "new T5PackLayer(r, e.getEntityModels())",
        "e.register(ParachuteKeys.PULL)"))
    RG = S["parachute/ParachuteRegistry.java"]
    res["A9 new ids registered"] = all(f'"{x}"' in RG for x in ("static_line_cable", "jump_light"))
    ca2 = body(PE, "public boolean cutAway(long gameTime) {")
    res["A9 code r1: a static-line pull's hold survives the round trip (grace)"] = "gameTime - cutLast > 2 && gameTime - cutHeldFrom > CUT_GRACE" in ca2 and "CUT_GRACE = 20" in PE
    sf = body(PE, "private void serverFlying() {")
    res["A9 code r1: a cut-away cools the pack down"] = ("setState(CUT);\n\t\t\tcoolCutPack();" in sf and "serverRider = rider.getUUID();" in sf
                                                       and "addCooldown(kind() == ROUND ? ParachuteRegistry.PACK.get()" in PE)
    CB = S["parachute/StaticLineCableBlock.java"]
    oc = body(H, "public static boolean onSameCable(")
    res["A9 code r1: a right click anywhere on his cable unhooks; none seated"] = ("if (StaticLineHooks.onSameCable(sp, level, pos)) {" in CB and "a >= h.lo && a <= h.hi" in oc
                                                                                 and "across == across0" in oc and "player.isPassenger()" in CB)
    oe = body(E, "public static void onBlockClick(")
    res["A9 code r1: the pull's block click is not used on the server"] = ("!e.getLevel().isClientSide()" in oe and "chute.age() < FRESH" in oe and "e.setCanceled(true);" in oe)
    res["A9 code r1: worn only from the ground"] = "kind == ParachuteEntity.ROUND && player.onGround() && !player.isPassenger()" in IT
    st = body(BE, "public static void serverTick(")
    res["A9 code r1: a cable drops hooks the server does not hold; far players get no line"] = (
        "StaticLineHooks.hookedTo(id, level.dimension(), pos)" in st and "snap.distanceTo(pack) > StaticLineMath.FAR" in S["client/StaticLineCableRenderer.java"])
    res["A9 code r1: the roll's pairing cleared every frame"] = "Stage.AFTER_SKY" in LR and "PUSHED.clear();" in LR
    PO = S["client/ParachutePose.java"]
    res["A9 the pose: count while filling, door when hooked and crouched"] = ("count(model, chute, age);" in PO and "door(model, entity);" in PO
                                                                              and "StaticLineClient.hooked(entity.getUUID())" in PO)
    return res


# ---- A10: the old tests -------------------------------------------------------------------------------------------------

OLD = ["test_parachute.py", "test_paraglider_lines_smoke.py", "test_retro_chute.py", "test_drag_chute.py", "test_rappel.py",
       "test_rappel_mp.py", "test_rappel_topout.py", "test_rappel_anchor_model.py"]


def old_tests():
    res = {}
    for t in OLD:
        r = subprocess.run([sys.executable, str(ROOT / "tools/ai" / t)], capture_output=True, text=True, timeout=1500, cwd=ROOT)
        res[f"A10 {t}"] = r.returncode == 0
        last = (r.stdout.strip().splitlines() or [""])[-1]
        print(f"  {t}: {last}")
    with tempfile.TemporaryDirectory(prefix="pc6-demo-") as tmp:
        r = subprocess.run([sys.executable, str(ROOT / "tools/ai/build_parachute_demo.py"), "--out", str(Path(tmp) / "d.html")],
                           capture_output=True, text=True, timeout=300, cwd=ROOT)
        res["A10 build_parachute_demo.py"] = r.returncode == 0 and (Path(tmp) / "d.html").exists()
    return res


# ---- A11: mutants -------------------------------------------------------------------------------------------------------

MUTANTS = [
    ("opens without 4 ticks off the deck", "parachute/StaticLineMath.java", "airborneTicks >= AIRBORNE && ", ""),
    ("opens without being under the deck", "parachute/StaticLineMath.java", "belowDeck > BELOW_DECK && ", ""),
    ("unhooks on the cable's ship", "parachute/StaticLineMath.java", "onGround && !onCableShip && dist > LINE", "onGround && dist > LINE"),
    ("t5Clock's streamer stretch off", "parachute/RoundShape.java", "return 6.0 + (t - 3.0);", "return 6.0 + (t - 3.0) * 0.5;"),
    ("shock never settles", "parachute/RoundShape.java", "13.5 * Math.exp(-t / 90.0) * Math.sin(0.0625 * t)", "13.5 * Math.sin(0.0625 * t)"),
    ("trail never fades", "parachute/RoundShape.java", "k = 1.0 - smooth(clamp(sinceFull / TRAIL_FADE, 0.0, 1.0));", "k = 1.0;"),
    ("trail banks the wrong way", "parachute/RoundShape.java", "bank = -Math.toDegrees(Math.atan2(side, down));", "bank = Math.toDegrees(Math.atan2(side, down));"),
    ("the roll sinks into the ground", "parachute/ParachuteShape.java", "- 0.45 * Math.sin(Math.toRadians(roll))", "- 0.9 * Math.sin(Math.toRadians(roll))"),
    ("the red handle on the left", "client/T5PackModel.java", ".texOffs(16, 40).addBox(-6.425F, 7.5F, -4.65F", ".texOffs(16, 40).addBox(5.975F, 7.5F, -4.65F"),
    ("a strap floating off the body", "client/T5PackModel.java", ".texOffs(0, 24).addBox(-4.3F, 3.25F, -2.55F, 8.6F, 1.1F, 0.5F)",
     ".texOffs(0, 24).addBox(-4.3F, 3.25F, -3.55F, 8.6F, 1.1F, 0.5F)"),
    ("the band in every canopy", "client/RoundCanopyDraw.java", "skin(vc, m, nm, p, outer, rgb, light, -1);", "skin(vc, m, nm, p, outer, rgb, light, BAND_RGB);"),
    ("every canopy drawn as the T-5", "client/RoundCanopyDraw.java", "if (t5) {\n\t\t\tdrawT5(", "if (true) {\n\t\t\tdrawT5("),
    ("hooks saved", "parachute/StaticLineCableBlockEntity.java", "\t@Override\n\tpublic CompoundTag getUpdateTag() {",
     "\t@Override\n\tprotected void saveAdditional(CompoundTag x) {\n\t\tsuper.saveAdditional(x);\n\t\tx.put(\"Hooks\", getUpdateTag().get(\"Hooks\"));\n\t}\n\n\t@Override\n\tpublic CompoundTag getUpdateTag() {"),
    ("pull without the cooldown", "parachute/ParachutePacks.java", " || player.getCooldowns().isOnCooldown(item)", ""),
    ("cut-away does not wait for a release", "parachute/ParachuteEntity.java", "\t\tif (cutHeld) {\n\t\t\tif (gameTime - cutLast > 2 && gameTime - cutHeldFrom > CUT_GRACE) {",
     "\t\tif (false) {\n\t\t\tif (gameTime - cutLast > 2 && gameTime - cutHeldFrom > CUT_GRACE) {"),
    ("the round trip taken for a release", "parachute/ParachuteEntity.java", "gameTime - cutLast > 2 && gameTime - cutHeldFrom > CUT_GRACE", "gameTime - cutLast > 2"),
    ("no cooldown after a cut-away", "parachute/ParachuteEntity.java", "\t\t\tsetState(CUT);\n\t\t\tcoolCutPack();", "\t\t\tsetState(CUT);"),
    ("another block of the cable hooks again", "parachute/StaticLineCableBlock.java", "if (StaticLineHooks.onSameCable(sp, level, pos)) {", "if (StaticLineHooks.onSameCable(sp, level, pos) && false) {"),
    ("the server also uses the pull's block click", "parachute/StaticLineEvents.java", "\t\t\te.setCanceled(true);", "\t\t\te.setCanceled(false);"),
    ("worn in the air swaps an elytra off", "parachute/ParachuteItem.java", "kind == ParachuteEntity.ROUND && player.onGround() && !player.isPassenger()", "kind == ParachuteEntity.ROUND && !canDeploy(player) && !player.isPassenger()"),
    ("opens without asking canDeploy", "parachute/StaticLineHooks.java", "belowDeck, ParachuteItem.canDeploy(p), onCableShip)", "belowDeck, true, onCableShip)"),
    ("loads the cable's chunk", "parachute/StaticLineHooks.java", "if (level.getChunkSource().getChunkNow(ref.cable.getX() >> 4, ref.cable.getZ() >> 4) == null) {",
     "if (level.getChunkSource().getChunk(ref.cable.getX() >> 4, ref.cable.getZ() >> 4, false) == null) {"),
]


def all_checks(S):
    res, err = run_harness(S)
    if err.strip() and not all(res.values()):
        print(err)
    res.update(model_checks(S["client/T5PackModel.java"]))
    res.update(source_checks(S))
    return res


def main():
    quick = "--quick" in sys.argv
    S = read_all()
    ok, out = parse_only([J / f for f in ALL])
    print(("ok   " if ok else "FAIL ") + f"A0 {len(ALL)} Java files parse")
    if not ok:
        print(out)
    res = all_checks(S)
    res.update(art_checks())
    res["A0 Java files parse"] = ok
    if not quick:
        res.update(old_tests())
    fails = [k for k, v in res.items() if not v]
    for k in sorted(res):
        print(("ok   " if res[k] else "FAIL ") + k)
    caught = 0
    for name, rel, old, new in MUTANTS:
        if S[rel].count(old) != 1:
            print(f"FAIL A11 mutant anchor not found once: {name}")
            fails.append("A11 " + name)
            continue
        M = dict(S)
        M[rel] = S[rel].replace(old, new)
        r = all_checks(M)
        broke = [k for k, v in r.items() if not v]
        if broke:
            caught += 1
        else:
            fails.append("A11 " + name)
            print(f"FAIL A11 mutant survived: {name}")
    print(f"A11 mutants caught: {caught}/{len(MUTANTS)}")
    total = len(res) + len(MUTANTS)
    print(f"{total - len(fails)}/{total} passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
