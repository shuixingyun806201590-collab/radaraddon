"""Second-wave strike cut-in (StrikeCut, user 10-26 redo): the Java port flies the same as the accepted preview.

The preview's drawStrike (docs/ai/previews/campaign-contest-hud.html) is run in node for golden numbers - the sprung camera, both
Su-35s (position, nose, wing-up, pull) out of the flight sim, all six Tu-22M3s' poses, the meshes' part counts - and StrikeCut,
compiled against stubs (no Minecraft) with the shared CutMesh / CutPart, must give the same. Also: the fighters never jump or snap
(per-frame travel and attitude change), the whole cut draws at 60 Hz with only finite coordinates, no lambdas / nested classes.
Run: python tools/ai/test_contest_strike.py
"""
import json, re, shutil, subprocess, sys, tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_contest_mlrs import STUBS, method, java_tools  # noqa: E402

REPO = Path(__file__).resolve().parents[2]
CLIENT = REPO / "src/main/java/com/yourname/radaraddon/campaign/client"
PREVIEW = REPO / "docs/ai/previews/campaign-contest-hud.html"
FAILS = []
SAMPLES = [0, .5, 1.2, 2.0, 3.0, 3.8, 4.0, 4.3, 4.4, 4.6, 5.0, 5.5, 6.2, 7.1]


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


NODE = r'''
const SAMPLES = %s;
%s
const out = {cam: [], jets: [], bombs: [], su: SU35.length, tu: TU22.length};
for (const t of SAMPLES) {
  out.cam.push(strkCamAt(t));
  for (let k = 0; k < 2; k++) { const J = strkJet(k, t); out.jets.push([...J[0], ...J[1], ...J[2], J[3]]); }
  for (let i = 0; i < 6; i++) { const P = strkPose(u => strkBomb(i, u), t); out.bombs.push([...P[0], ...P[1], ...P[2]]); }
}
console.log(JSON.stringify(out));
'''


def golden(html):
    node = shutil.which("node")
    if not node:
        return None
    lines = html.split("\n")
    pick = [l for l in lines if l.startswith("const seg =") or l.startswith("const ease =") or l.startswith("const fHash =") or l.startswith("const ZONE_F =")]
    start = next(i for i, l in enumerate(lines) if l.startswith("const STRIKE_D ="))
    end = next(i for i, l in enumerate(lines) if l.startswith("function strkMesh("))
    with tempfile.TemporaryDirectory(prefix="strike-node-") as d:
        p = Path(d) / "g.js"
        p.write_text(NODE % (json.dumps(SAMPLES), "\n".join(pick + lines[start:end])), encoding="utf-8")
        return json.loads(subprocess.run([node, str(p)], check=True, capture_output=True, text=True).stdout)


HARNESS = r"""package com.yourname.radaraddon.campaign.client;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
public class StrikeHarness {
    static String arr(double[] v) { StringBuilder b = new StringBuilder("["); for (int i = 0; i < v.length; i++) { if (i > 0) b.append(','); b.append(v[i]); } return b.append(']').toString(); }
    public static void main(String[] a) {
        double[] S = SAMPLES;
        StringBuilder cam = new StringBuilder("["), jets = new StringBuilder("["), bombs = new StringBuilder("[");
        for (int n = 0; n < S.length; n++) {
            if (n > 0) { cam.append(','); jets.append(','); bombs.append(','); }
            cam.append(arr(StrikeCut.camAt(S[n])));
            jets.append(arr(StrikeCut.jet(0, S[n]))).append(',').append(arr(StrikeCut.jet(1, S[n])));
            for (int i = 0; i < 6; i++) { double[][] p = StrikeCut.bombPose(i, S[n]); if (i > 0) bombs.append(','); bombs.append(arr(new double[]{p[0][0], p[0][1], p[0][2], p[1][0], p[1][1], p[1][2], p[2][0], p[2][1], p[2][2]})); }
        }
        double step = 0, turn = 0;
        for (int k = 0; k < 2; k++) {
            double[] prev = StrikeCut.jet(k, 0);
            for (int f = 1; f <= 432; f++) {
                double[] p = StrikeCut.jet(k, f / 60.0);
                step = Math.max(step, Math.sqrt(sq(p[0] - prev[0]) + sq(p[1] - prev[1]) + sq(p[2] - prev[2])));
                double df = Math.acos(Math.min(1, p[3] * prev[3] + p[4] * prev[4] + p[5] * prev[5])), du = Math.acos(Math.min(1, p[6] * prev[6] + p[7] * prev[7] + p[8] * prev[8]));
                turn = Math.max(turn, Math.toDegrees(df + du));
                prev = p;
            }
        }
        double pan = 0;
        double[] pc = StrikeCut.camAt(0);
        for (int f = 1; f <= 432; f++) { double[] c = StrikeCut.camAt(f / 60.0); pan = Math.max(pan, Math.abs(c[3] - pc[3]) + Math.abs(c[4] - pc[4])); pc = c; }
        GuiGraphics g = new GuiGraphics();
        int bottom = 0, off = 0;
        long t0 = System.nanoTime();
        for (int f = -5; f <= 440; f++) { int b = StrikeCut.draw(g, new Font(), f / 60.0, 640, .5f); if (f >= 0 && f <= 432) bottom = Math.max(bottom, b); else if (b != 0) off++; }
        double ms = (System.nanoTime() - t0) / 1e6 / 446;
        System.out.println("{\"cam\":" + cam + "],\"jets\":" + jets + "],\"bombs\":" + bombs + "],\"su\":" + StrikeCut.SU35.length + ",\"tu\":" + StrikeCut.TU22.length
                + ",\"step\":" + step + ",\"turn\":" + turn + ",\"pan\":" + pan + ",\"bottom\":" + bottom + ",\"off\":" + off + ",\"draws\":" + ThreatCanvas.draws
                + ",\"tris\":" + ThreatCanvas.tris + ",\"bad\":" + ThreatCanvas.bad + ",\"texts\":" + ContestHud.texts + ",\"ms\":" + ms + "}");
    }
    static double sq(double v) { return v * v; }
}"""


def main():
    html = PREVIEW.read_text(encoding="utf-8")
    hud = (CLIENT / "ContestHud.java").read_text(encoding="utf-8")
    cut = (CLIENT / "StrikeCut.java").read_text(encoding="utf-8")
    mesh = (CLIENT / "CutMesh.java").read_text(encoding="utf-8")
    part = (CLIENT / "CutPart.java").read_text(encoding="utf-8")
    icons = (CLIENT / "ThreatIcons.java").read_text(encoding="utf-8")

    code = re.sub(r"/\*.*?\*/|//[^\n]*", "", cut, flags=re.S)
    check("->" not in code and not re.search(r"new [\w.<>]+\([^)]*\)\s*\{", code) and not re.search(r"\n    (?:static )?(?:final )?(?:class|record|enum|interface) ", code) and "final class StrikeCut" in cut,
          "StrikeCut: top-level, no lambdas, anonymous or nested classes")
    check("strikeCut(" not in hud and "VICS" not in hud and "jetShape(" not in hud, "the old 2D strike cut is gone from ContestHud")
    for js, jv in (("STRIKE_D", "D"), ("STRK_V", "V"), ("STRK_DECK", "DECK"), ("STRK_SUN", "SUN"), ("STRK_GRP", "GRP"), ("STRK_SLOT", "SLOT"), ("STRK_PASS", "PASS"), ("STRK_RIP", "RIP"), ("STRK_JSLOT", "JSLOT")):
        jm = re.search(r"\b" + js + r" = (\[.*?\]|-?[\d.]+)[,;]", html)
        mm = re.search(r"\b" + jv + r" = (\{.*?\}|-?[\d.]+)[,;]", cut)
        a = [float(x) for x in re.findall(r"-?\d*\.?\d+", jm.group(1))] if jm else None
        b = [float(x) for x in re.findall(r"-?\d*\.?\d+", mm.group(1))] if mm else None
        check(a is not None and a == b, js + " is the same in the preview and in Java")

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
    static void cutTitle(GuiGraphics g, Font font, ThreatCanvas c, double t, double cx, double bw, double y, double bh, double top, double h, float al, double edge, String sub, String title) { ThreatCanvas.ok(top); ThreatCanvas.ok(h); }
}""" % (re.search(r"ZONE_F = ([\d.]+)", hud).group(1), consts, helpers)
    files = dict(STUBS)
    pkg = "com/yourname/radaraddon/campaign/client/"
    files[pkg + "ContestHud.java"] = stub_hud
    files[pkg + "ThreatIcons.java"] = "package com.yourname.radaraddon.campaign.client;\nfinal class ThreatIcons {\n" + ease + "\n}"
    files[pkg + "StrikeHarness.java"] = HARNESS.replace("SAMPLES;", "new double[]{" + ",".join(repr(float(s)) for s in SAMPLES) + "};")
    files[pkg + "StrikeCut.java"] = cut
    files[pkg + "CutMesh.java"] = mesh
    files[pkg + "CutPart.java"] = part
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="contest-strike-") as d:
        work = Path(d)
        for rel, text in files.items():
            (work / "src" / rel).parent.mkdir(parents=True, exist_ok=True)
            (work / "src" / rel).write_text(text, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", str(work / "out")] + [str(work / "src" / r) for r in files], check=True)
        out = json.loads(subprocess.run([java, "-cp", str(work / "out"), "com.yourname.radaraddon.campaign.client.StrikeHarness"], check=True, capture_output=True, text=True).stdout)

    def worst(a, b):
        if len(a) != len(b):
            return float("inf")
        return max(max(abs(p - q) for p, q in zip(x, y)) for x, y in zip(a, b))

    if gold is None:
        print("SKIP golden numbers (no node)")
    else:
        print("cam %.3g jets %.3g bombs %.3g" % (worst(gold["cam"], out["cam"]), worst(gold["jets"], out["jets"]), worst(gold["bombs"], out["bombs"])))
        check(worst(gold["cam"], out["cam"]) < 1e-6, "the sprung camera matches the preview at %d times" % len(SAMPLES))
        check(worst(gold["jets"], out["jets"]) < 1e-6, "both Su-35s (position, nose, wing-up, pull) match the preview's flight sim")
        check(worst(gold["bombs"], out["bombs"]) < 1e-6, "all six Tu-22M3s' poses match the preview")
        check(gold["su"] == out["su"] and gold["tu"] == out["tu"], "Su-35 and Tu-22M3 meshes have the preview's parts (%d / %d)" % (out["su"], out["tu"]))
    print("flight: step %.3f m turn %.2f deg pan %.2f deg; draw: bottom %d off %d draws %d tris %d bad %d texts %d %.2f ms/frame (stub canvas)"
          % (out["step"], out["turn"], out["pan"], out["bottom"], out["off"], out["draws"], out["tris"], out["bad"], out["texts"], out["ms"]))
    check(out["step"] < 7.5, "no jumps: the most a fighter moves in a frame (group frame) stays at its closing speed (< 7.5 m at 60 Hz)")
    check(out["turn"] < 12, "attitude never snaps (< 12 deg nose + wing-up per frame, the barrel roll included)")
    check(out["pan"] < 6, "the camera never jerks (< 6 deg yaw + pitch per frame)")
    check(out["bottom"] == 148 and out["off"] == 0, "the band ends at y 148 while shown and draws nothing outside its 7.2 s")
    check(out["bad"] == 0 and out["draws"] > 50000 and out["texts"] > 1000, "the whole cut draws at 60 Hz with only finite coordinates")
    check(out["tris"] / 446 < 60000, "under 60k triangles a frame on average (%d)" % (out["tris"] / 446))
    print("ALL PASS" if not FAILS else "FAILED: %d" % len(FAILS))
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()
