"""MLRS side mission (MLRS-1, user 10-26): the cut-in's Java port, the battery's ballistics, the wiring.

1. Cut-in (MlrsCut): the preview's drawMlrs (docs/ai/previews/campaign-contest-hud.html) is run in node for golden numbers - the
   camera in all three shots, rockets in flight, smoke puffs, the meshes' part counts - and MlrsCut, compiled against stubs (no
   Minecraft), must give the same; the whole cut drawn at 60 Hz gives only finite coordinates; no lambdas / anonymous classes.
2. Ballistics (CampaignMlrs.velocity): a rocket flown tick by tick as FarRocketOps.tickBallistic flies it (gravity added, then the
   move) lands within a few blocks of the target at every range the battery is laid at (1.2-4 km) and up/down hill; beyond reach it
   leaves at full speed.
3. Wiring (source contract): kind/block/blockstate/lang/meshes/textures, the save keys, the server tick, the HUD calls, the cut-in's
   queue/guard/dispatch/reset, the bread arsenal rocket and its no-grief flag.
Run: python tools/ai/test_contest_mlrs.py
"""
import json, os, re, shutil, subprocess, sys, tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / "src/main/java/com/yourname/radaraddon"
CLIENT = SRC / "campaign/client"
RES = REPO / "src/main/resources/assets/radaraddon"
PREVIEW = REPO / "docs/ai/previews/campaign-contest-hud.html"
FAILS = []


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


def method(src, name):
    m = re.search(r"\n    (?:private |public )?static [\w\[\]<>]+ " + name + r"\(", src)
    if not m:
        raise SystemExit("method missing: " + name)
    i = src.index("{", m.end())
    depth = 0
    for k in range(i, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[m.start():k + 1]
    raise SystemExit("unbalanced: " + name)


def java_tools():
    homes = [os.environ.get("JAVA_HOME"), "C:/Program Files/BellSoft/LibericaJDK-17"]
    suffix = ".exe" if os.name == "nt" else ""
    for home in homes:
        if home:
            javac, java = Path(home) / "bin" / ("javac" + suffix), Path(home) / "bin" / ("java" + suffix)
            if javac.is_file() and java.is_file():
                return str(javac), str(java)
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        raise SystemExit("Java 17+ javac/java required; set JAVA_HOME")
    return javac, java


SAMPLES = [0, .3, 1.0, 2.0, 2.34, 2.36, 3.0, 4.0, 4.06, 5.0, 6.0, 6.59]

NODE = r'''
const SAMPLES = %s;
%s
rktElev(50 * Math.PI / 180);
const out = {cam: [], rounds: [], puffs: [], smerch: SMERCH.length, rocket: ROCKET.length};
for (const t of SAMPLES) {
  out.cam.push(rktCamAt(t));
  for (let i = 0; i < 3; i++) for (const k of [0, 3, 11]) { const R = rktRound(i, k, t); out.rounds.push(R ? [...R[0], R[1], ...R[2], ...R[3]] : null); }
  for (let i = 0; i < 3; i++) { const L = RKT_LAUNCHERS[i]; for (const k of [0, 5]) { const a = t - L[3] - k * L[4]; if (a < 0) continue; for (const j of [0, 4, 9]) { const p = rktPuff(i, k, j, a, rktAxis(i)); out.puffs.push([i, k, j, a, ...p[0], p[1], p[2]]); } } }
}
console.log(JSON.stringify(out));
'''


def golden(html):
    lines = html.split("\n")
    pick = [l for l in lines if l.startswith("const seg =") or l.startswith("const ease =") or l.startswith("const fHash =") or l.startswith("const ZONE_F =")]
    start = next(i for i, l in enumerate(lines) if l.startswith("const RKT_D ="))
    end = next(i for i, l in enumerate(lines) if l.startswith("function rktSoft("))
    js = NODE % (json.dumps(SAMPLES), "\n".join(pick + lines[start:end]))
    node = shutil.which("node")
    if not node:
        return None
    with tempfile.TemporaryDirectory(prefix="mlrs-node-") as d:
        p = Path(d) / "g.js"
        p.write_text(js, encoding="utf-8")
        return json.loads(subprocess.run([node, str(p)], check=True, capture_output=True, text=True).stdout)


STUBS = {
    "net/minecraft/client/gui/Font.java": "package net.minecraft.client.gui; public class Font {}",
    "net/minecraft/client/gui/GuiGraphics.java": """package net.minecraft.client.gui;
public class GuiGraphics {
    public static class Last { public Object pose() { return null; } }
    public static class Pose { public Last last() { return new Last(); } }
    public void enableScissor(int a, int b, int c, int d) {}
    public void disableScissor() {}
    public Pose pose() { return new Pose(); }
}""",
    "com/yourname/radaraddon/campaign/client/ThreatCanvas.java": """package com.yourname.radaraddon.campaign.client;
final class ThreatCanvas {
    static long draws, bad, tris;
    float alpha = 1;
    ThreatCanvas(Object m, float px) {}
    void begin() {} void end() {} void push() {} void pop() {}
    void translate(double x, double y) { ok(x); ok(y); } void rotate(double d) { ok(d); }
    static void ok(double v) { if (!Double.isFinite(v)) bad++; }
    void fill(double[] p, int rgb, float al) { draws++; tris += Math.max(0, p.length / 2 - 2); for (double v : p) ok(v); ok(al); if (p.length < 6 || (p.length & 1) == 1) bad++; }
    void line(double x1, double y1, double x2, double y2, double w, int rgb, float al) { draws++; ok(x1); ok(y1); ok(x2); ok(y2); ok(w); ok(al); }
    void stroke(double[] p, boolean closed, double w, int rgb, float al) { draws++; for (double v : p) ok(v); ok(w); }
    static double[] circle(double cx, double cy, double rx, double ry) {
        double[] o = new double[32];
        for (int k = 0; k < 16; k++) { double a = k * Math.PI * 2 / 16; o[2 * k] = cx + Math.cos(a) * rx; o[2 * k + 1] = cy + Math.sin(a) * ry; }
        return o;
    }
}""",
}


def main():
    html = PREVIEW.read_text(encoding="utf-8")
    hud = (CLIENT / "ContestHud.java").read_text(encoding="utf-8")
    cut = (CLIENT / "MlrsCut.java").read_text(encoding="utf-8")
    part = (CLIENT / "CutPart.java").read_text(encoding="utf-8")
    meshsrc = (CLIENT / "CutMesh.java").read_text(encoding="utf-8")
    mlrs = (SRC / "campaign/CampaignMlrs.java").read_text(encoding="utf-8")
    icons = (CLIENT / "ThreatIcons.java").read_text(encoding="utf-8")

    # ---- source contract: the cut-in ----
    for name, s in (("MlrsCut", cut), ("CutPart", part), ("CutMesh", meshsrc), ("CampaignMlrs", mlrs)):
        code = re.sub(r"/\*.*?\*/|//[^\n]*", "", s, flags=re.S)
        check("->" not in code and not re.search(r"new [\w.<>]+\([^)]*\)\s*\{", code) and not re.search(r"\n    (?:static )?(?:final )?(?:class|record|enum|interface) ", code), name + ": no lambdas, anonymous or nested classes (render/tick path)")
    check("final class CutPart" in part and "final class MlrsCut" in cut and "final class CutMesh" in meshsrc, "the cut, the shared mesh painter and its part data are top-level classes")
    check("public static void mlrs(int count, int limitSec) { mlrsAt = queue(0, MlrsCut.D);" in hud, "ContestHud.mlrs queues the cut behind whatever holds the band")
    check("now - mlrsAt > MlrsCut.D" in hud and "MlrsCut.draw(g, font, now - mlrsAt, w, minPx, mlrsCount, mlrsLimit)" in hud and "closedAt = mlrsAt = " in hud, "the cut is kept alive while shown, drawn, and reset on clear")
    check('"SIDE MISSION · DESTROY THE ENEMY MLRS", "支线任务 · 摧毁敌方火箭炮", ContestHud.AMB' in cut, "title and amber accent as the preview")
    for name in ("RKT_D", "RKT_CUTS", "RKT_LAUNCHERS", "RKT_CHASE", "RKT_ROWS", "RKT_COLS", "RKT_PL", "RKT_ORDER", "RKT_PIV"):
        jm = re.search(r"\b" + name + r" = (\[.*?\]|[\d.]+)[,;]", html)
        jv = [float(x) for x in re.findall(r"-?\d*\.?\d+", jm.group(1))] if jm else None
        jn = {"RKT_D": "D", "RKT_CUTS": "CUTS", "RKT_LAUNCHERS": "LAUNCHERS", "RKT_CHASE": "CHASE", "RKT_ROWS": "ROWS", "RKT_COLS": "COLS", "RKT_PL": "PL", "RKT_ORDER": "ORDER", "RKT_PIV": "PIV"}[name]
        mm = re.search(r"\b" + jn + r" = (\{.*?\}|[\d.]+)[,;]", cut)
        mv = [float(x) for x in re.findall(r"-?\d*\.?\d+", mm.group(1))] if mm else None
        check(jv is not None and jv == mv, name + " is the same in the preview and in Java")

    # ---- the cut-in against the preview ----
    gold = golden(html)
    ease = "\n".join(l for l in icons.split("\n") if re.match(r"\s+static double (seg|ease)\(", l))
    helpers = "\n".join(method(hud, n) for n in ("frontProj", "frontHull", "fHash", "mix", "outCubic", "flicker", "rect"))
    consts = "\n".join(l for l in hud.split("\n") if re.match(r"\s+static final int W = ", l))
    stub_hud = """package com.yourname.radaraddon.campaign.client;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
final class ContestHud {
    static final double ZONE_F = %s;
%s
%s
    static long texts;
    static void text(GuiGraphics g, Font f, String s, double x, double y, double size, int rgb, float al, int align, double track) { texts++; ThreatCanvas.ok(x); ThreatCanvas.ok(y); ThreatCanvas.ok(al); }
    static String decode(String s, double t, double d) { return s; }
    static void cutTitle(GuiGraphics g, Font font, ThreatCanvas c, double t, double cx, double bw, double y, double bh, double top, double h, float al, double edge, String sub, String title, int accent) { ThreatCanvas.ok(top); ThreatCanvas.ok(h); }
}""" % (re.search(r"ZONE_F = ([\d.]+)", hud).group(1), consts, helpers)
    icons_stub = "package com.yourname.radaraddon.campaign.client;\nfinal class ThreatIcons {\n" + ease + "\n}"
    harness = r"""package com.yourname.radaraddon.campaign.client;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
public class MlrsHarness {
    static String arr(double[] v) { if (v == null) return "null"; StringBuilder b = new StringBuilder("["); for (int i = 0; i < v.length; i++) { if (i > 0) b.append(','); b.append(v[i]); } return b.append(']').toString(); }
    public static void main(String[] a) {
        double[] S = SAMPLES;
        StringBuilder o = new StringBuilder("{\"cam\":[");
        for (int n = 0; n < S.length; n++) { if (n > 0) o.append(','); o.append(arr(MlrsCut.camAt(S[n]))); }
        o.append("],\"rounds\":[");
        boolean first = true;
        for (double t : S) for (int i = 0; i < 3; i++) for (int k : new int[]{0, 3, 11}) { if (!first) o.append(','); first = false; o.append(arr(MlrsCut.round(i, k, t))); }
        o.append("],\"puffs\":[");
        first = true;
        for (double t : S) for (int i = 0; i < 3; i++) for (int k : new int[]{0, 5}) {
            double ag = t - MlrsCut.LAUNCHERS[i][3] - k * MlrsCut.LAUNCHERS[i][4];
            if (ag < 0) continue;
            for (int j : new int[]{0, 4, 9}) { double[] p = MlrsCut.puff(i, k, j, ag, MlrsCut.axis(i)); if (!first) o.append(','); first = false; o.append(arr(new double[]{i, k, j, ag, p[0], p[1], p[2], p[3], p[4]})); }
        }
        o.append("],\"smerch\":").append(MlrsCut.SMERCH.length).append(",\"rocket\":").append(MlrsCut.ROCKET.length);
        GuiGraphics g = new GuiGraphics();
        int bottom = 0, off = 0;
        long t0 = System.nanoTime();
        for (int f = -5; f <= 410; f++) { int b = MlrsCut.draw(g, new Font(), f / 60.0, 640, .5f, 3, 480); if (f >= 0 && f <= 396) bottom = Math.max(bottom, b); else if (b != 0) off++; }
        double ms = (System.nanoTime() - t0) / 1e6 / 416;
        o.append(",\"bottom\":").append(bottom).append(",\"off\":").append(off).append(",\"draws\":").append(ThreatCanvas.draws).append(",\"tris\":").append(ThreatCanvas.tris).append(",\"bad\":").append(ThreatCanvas.bad).append(",\"texts\":").append(ContestHud.texts).append(",\"ms\":").append(ms).append('}');
        System.out.println(o);
    }
}""".replace("SAMPLES;", "new double[]{" + ",".join(repr(float(s)) for s in SAMPLES) + "};")
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="contest-mlrs-") as d:
        work = Path(d)
        files = dict(STUBS)
        files["com/yourname/radaraddon/campaign/client/ContestHud.java"] = stub_hud
        files["com/yourname/radaraddon/campaign/client/ThreatIcons.java"] = icons_stub
        files["com/yourname/radaraddon/campaign/client/MlrsHarness.java"] = harness
        files["com/yourname/radaraddon/campaign/client/MlrsCut.java"] = cut
        files["com/yourname/radaraddon/campaign/client/CutPart.java"] = part
        files["com/yourname/radaraddon/campaign/client/CutMesh.java"] = meshsrc
        for rel, text in files.items():
            (work / "src" / rel).parent.mkdir(parents=True, exist_ok=True)
            (work / "src" / rel).write_text(text, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", str(work / "out")] + [str(work / "src" / r) for r in files], check=True)
        out = json.loads(subprocess.run([java, "-cp", str(work / "out"), "com.yourname.radaraddon.campaign.client.MlrsHarness"], check=True, capture_output=True, text=True).stdout)

    def worst(a, b):
        w = 0.0
        for x, y in zip(a, b):
            if x is None or y is None:
                if (x is None) != (y is None):
                    return float("inf")
                continue
            w = max(w, max(abs(p - q) for p, q in zip(x, y)))
        return w if len(a) == len(b) else float("inf")

    if gold is None:
        print("SKIP golden numbers (no node)")
    else:
        print("cam %.3g rounds %.3g puffs %.3g" % (worst(gold["cam"], out["cam"]), worst(gold["rounds"], out["rounds"]), worst(gold["puffs"], out["puffs"])))
        check(worst(gold["cam"], out["cam"]) < 1e-6, "camera matches the preview in all three shots (12 times)")
        check(worst(gold["rounds"], out["rounds"]) < 1e-6, "rockets (nose, time flown, muzzle, axis) match the preview")
        check(worst(gold["puffs"], out["puffs"]) < 1e-6, "launch smoke (muzzle, back blast, ground) matches the preview")
        check(gold["smerch"] == out["smerch"] and gold["rocket"] == out["rocket"], "the Smerch and rocket meshes have the preview's parts (%d / %d)" % (out["smerch"], out["rocket"]))
    print("draw: bottom %d off %d draws %d tris %d bad %d texts %d %.2f ms/frame (stub canvas)" % (out["bottom"], out["off"], out["draws"], out["tris"], out["bad"], out["texts"], out["ms"]))
    check(out["bottom"] == 148 and out["off"] == 0, "the band ends at y 148 while shown and draws nothing outside its 6.6 s")
    check(out["bad"] == 0 and out["draws"] > 50000 and out["texts"] > 1000, "the whole cut draws at 60 Hz with only finite coordinates")
    check(out["tris"] / 416 < 60000, "under 60k triangles a frame on average (%d)" % (out["tris"] / 416))

    # ---- ballistics ----
    vel = method(mlrs, "velocity")
    bal = r"""public class Bal {
    record Vec3(double x, double y, double z) {}
    static final double ELEVATION = Math.toRadians(40), GRAVITY = 0.03, MAX_SPEED = 12.5;
""" + vel + r"""
    public static void main(String[] a) {
        double worst = 0, worstRel = 0; int n = 0;
        for (double R = 1000; R <= 4400; R += 200) for (double h = -40; h <= 80; h += 30) for (double ang = 0; ang < 6.28; ang += 1.3) {
            Vec3 m = new Vec3(100, 70, -50), t = new Vec3(m.x() + Math.cos(ang) * R, m.y() + h, m.z() + Math.sin(ang) * R);
            Vec3 v = velocity(m, t);
            double px = m.x(), py = m.y(), pz = m.z(), vx = v.x(), vy = v.y(), vz = v.z();
            int k = 0;
            while (k++ < 1000) {
                vy -= GRAVITY;   // FarRocketOps.tickBallistic: gravity, then the move
                double nx = px + vx, ny = py + vy, nz = pz + vz;
                if (vy < 0 && ny <= t.y()) { double f = (py - t.y()) / (py - ny); px += vx * f; pz += vz * f; py = t.y(); break; }
                px = nx; py = ny; pz = nz;
            }
            double miss = Math.hypot(px - t.x(), pz - t.z());
            worst = Math.max(worst, miss); worstRel = Math.max(worstRel, miss / R); n++;
            if (k >= 1000) System.out.println("life " + R + " " + h);
        }
        Vec3 far = velocity(new Vec3(0, 0, 0), new Vec3(9000, 0, 0));
        System.out.println("shots " + n + " miss " + worst + " rel " + worstRel + " far " + Math.sqrt(far.x() * far.x() + far.y() * far.y() + far.z() * far.z()));
    }
}"""
    with tempfile.TemporaryDirectory(prefix="mlrs-bal-") as d:
        (Path(d) / "Bal.java").write_text(bal, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", d, str(Path(d) / "Bal.java")], check=True)
        res = subprocess.run([java, "-cp", d, "Bal"], check=True, capture_output=True, text=True).stdout
    print(res.strip())
    nums = dict(re.findall(r"(\w+) ([0-9.E-]+)", res))
    check(float(nums["miss"]) < 3, "every round lands within 3 blocks of its scatter point, 1-4.4 km, 40 m down to 80 m up hill (dispersion is 28-40)")
    check("life" not in res, "every round lands inside the rocket's 1000-tick life")
    check(12.5 <= float(nums["far"]) < 12.5 + .016, "out of reach: full speed (12.5 blocks/tick plus the half tick of gravity added back), never faster")
    check("GRAVITY = -FarRocketOps.GRAVITY" in mlrs and "public static final double GRAVITY = -0.03;" in (SRC / "bread/cannon/FarRocketOps.java").read_text(encoding="utf-8"), "the solver uses the far rocket's own gravity")

    # ---- the mission's wiring ----
    front = (SRC / "campaign/CampaignFront.java").read_text(encoding="utf-8")
    site = (SRC / "campaign/CampaignSite.java").read_text(encoding="utf-8")
    fhud = (CLIENT / "CampaignFrontHud.java").read_text(encoding="utf-8")
    ops = (SRC / "bread/cannon/FarRocketOps.java").read_text(encoding="utf-8")
    mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
    kind = (SRC / "campaign/CampaignKind.java").read_text(encoding="utf-8")
    check(kind.rstrip().count("SMERCH(") == 1 and kind.index("T72(") < kind.index("SMERCH("), "SMERCH kind appended after T72 (kinds are saved by name)")
    check('"campaign_smerch"' in mod and "CampaignKind.SMERCH" in mod and "CAMPAIGN_SMERCH.get()" in mod, "campaign_smerch block registered and in the vehicle block entity's blocks")
    check((RES / "blockstates/campaign_smerch.json").is_file() and "block.radaraddon.campaign_smerch" in (RES / "lang/zh_cn.json").read_text(encoding="utf-8") and "block.radaraddon.campaign_smerch" in (RES / "lang/en_us.json").read_text(encoding="utf-8"), "blockstate and both lang entries")
    models = {n: json.loads((RES / "vehicle_models" / (n + ".json")).read_text(encoding="utf-8")) for n in ("smerch", "smerch_lod1", "smerch_lod2", "smerch_wreck", "smerch_wreck_lod1", "smerch_wreck_lod2")}
    check(all(any(c["name"] == "turret" for c in m["nodes"][0]["children"]) for k, m in models.items() if "wreck" not in k), "the Smerch's launcher turntable is its own 'turret' node (it slews to the aim point), in every LOD")
    check((RES / "textures/vehicle/smerch.png").is_file() and (RES / "textures/vehicle/smerch_wreck.png").is_file(), "the art's textures for the launcher and its wreck")
    check("s.sideKind=mlrs&&CampaignMlrs.spawn(" in front and "CampaignMlrs.alive(d,s)" in front, "a held wave can open the MLRS side mission; it completes when no launcher stands")
    check('t.putInt("sideKind",sideKind)' in site and 't.put("mlrs",ml)' in site and "s.mlrs.size()<MLRS_CAP" in site, "side kind and the battery saved as optional keys, the list capped on load")
    check("CampaignMlrs.tick(l,d)" in (SRC / "campaign/CampaignRuntime.java").read_text(encoding="utf-8"), "the battery fires from the per-tick runtime")
    check("CampaignFront.holders(l, d, s)" in mlrs and "DISPERSION_PLAYER" in mlrs and "Math.sqrt(l.random.nextDouble())" in mlrs, "salvos aim at a player holding the node first, else the node; uniform scatter in the disc")
    check("FarRocketOps.fireCampaign(l, muzzle, v, true)" in mlrs and "MiluStrikeOps.NBT_NOGRIEF" in ops.split("public static boolean fireCampaign")[1][:3000], "bread arsenal far rocket (its own smoke, blast, sound), no block damage")
    tag = (REPO / "src/main/resources/data/radaraddon/tags/entity_types/chunkload_weapons.json").read_text(encoding="utf-8")
    check("case HE -> new FarrocketexplosiontansheEntity" in ops and '"radaraddon:farrocketexplosiontanshe"' in tag and "WeaponFlightChunkSupport.pulse(sl, rocket)" in ops.split("public static boolean fireCampaign")[1][:3000],
          "the rounds are the bread HE far rocket, a chunkload weapon: WeaponFlightChunkSupport tickets carry it through unloaded chunks")
    check("ContestHud.mlrs(s.getList(\"side\",10).size(),sec(s.getLong(\"sideLeft\")))" in fhud and '"支线完成 · 敌方火箭炮营全部摧毁"' in fhud, "HUD: the cut-in on start, its own completion line")

    print("ALL PASS" if not FAILS else "FAILED: %d" % len(FAILS))
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()
