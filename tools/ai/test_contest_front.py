"""First-wave cut-in (ContestHud.frontCut, user 10-26 redo): the Java port flies the same as the preview.

Extracts the cut's methods and constants from ContestHud.java into a stub harness (no Minecraft), then:
  - camera and every helicopter's pose at sample times match the preview's numbers (docs/ai/previews/campaign-contest-hud.html);
  - the helicopters never jump: per-frame travel stays at their speed, attitude changes stay small, wingmen never swap sides;
  - drawing the whole cut at 60 Hz produces only finite coordinates;
  - source contract: no lambdas / nested classes in the cut's render path, four helicopters (one Mi-8), flare salvoes,
    the preview and Java agree on the route and timing constants.
Run: python tools/ai/test_contest_front.py
"""
import json, os, re, shutil, subprocess, sys, tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
JAVA = REPO / "src/main/java/com/yourname/radaraddon/campaign/client/ContestHud.java"
ICONS = REPO / "src/main/java/com/yourname/radaraddon/campaign/client/ThreatIcons.java"
PREVIEW = REPO / "docs/ai/previews/campaign-contest-hud.html"

METHODS = ["frontCut", "sq", "fHash", "frontProj", "frontCamAt", "frontSigma", "frontRamp", "frontCurv", "frontPath", "frontHeli",
           "frontPose", "frontFlares", "frontPt", "frontRing", "frontHull", "frontProf", "frontTube", "frontFlat", "frontHind",
           "frontRotor", "frontTailRotor", "vgrad", "sky", "mix", "outCubic", "flicker", "rect"]

# Camera {x, y, z, yaw, pitch, zoom} and the four helicopters {x, y, z, nose, rotor axis} from the preview (frontCamAt / frontPose).
GOLDEN = json.loads(r'''[{"t":0,"cam":[1.2,-1.25,-1.5,1.18901562059,3.28716332138,1.7],"h":[[1.76972252791,3.13904220552,179.663894954,-0.149979532111,-0.088411589494,-0.984728150705,0.441758696999,0.885051003584,-0.146744589955],[-20.5809137314,4.9327350338,211.750861183,-0.242582008878,-0.21300689008,-0.946457623852,0.411933792075,0.860663992035,-0.299279207029],[-41.764760096,6.2981281078,245.181900336,-0.254639725479,-0.314285498115,-0.914539903931,0.244147197289,0.894184079805,-0.375269206676],[-3.58467579476,9.04145086023,277.977350249,-0.17506731908,-0.209585602861,-0.961990285223,-0.0106995759743,0.977427150102,-0.21100162397]]},{"t":0.7,"cam":[1.15692674568,-1.2019048563,-1.44907714545,-0.193838666634,3.5105273136,1.63383742911],"h":[[-1.50506392828,3.54118400561,135.291086256,-0.0662284443655,-0.0313334870619,-0.997312391252,0.272284771652,0.961004988367,-0.0482743768578],[-25.5915232118,4.93534356237,165.893673063,-0.0865422576277,-0.0125939304398,-0.996168575373,0.441469241831,0.895900053888,-0.0496789891232],[-48.4890530503,6.03553739093,198.418641278,-0.187437463443,-0.138262803568,-0.972497092257,0.453550265944,0.8660054547,-0.210539090651],[-11.2462935168,8.78623894042,233.530687873,-0.233237102958,-0.288014402194,-0.928788543174,0.22350382715,0.913682383269,-0.339456244238]]},{"t":1.6,"cam":[0.9740234375,-0.96923828125,-1.219921875,-1.86288602566,5.47460471188,1.21436672968],"h":[[-4.45499446398,4.16217611663,79.3103577352,-0.0826996544771,0.0390386947815,-0.995809593978,-0.348913224945,0.934854456808,0.0656254984337],[-28.7650230626,4.7931758599,108.286710711,-0.0592224244528,0.0518291578983,-0.996898411491,-0.139515951318,0.988419956308,0.0596765389396],[-53.4405411832,5.90142655435,137.88071988,-0.0532246060385,0.0133446745558,-0.998493395558,0.199444892124,0.979905944187,0.00246486368534],[-18.7609433889,8.86729421872,175.169155683,-0.132302351338,-0.0753969562334,-0.988337688658,0.428674588564,0.894680767161,-0.12563606963]]},{"t":2.4,"cam":[0.682626342773,-0.532112121582,-0.827801513672,-7.3632621365,9.04642515266,1.00264650284],"h":[[-9.46060211133,5.6871898358,31.7046777901,-0.142007357813,0.0718100085746,-0.987257429952,-0.326621397978,0.938106435421,0.115216223705],[-32.1956762261,5.72047442131,60.8474451672,-0.100115910936,0.035954997522,-0.994325923694,-0.306827013638,0.949527466037,0.0652286359162],[-55.8974343821,6.5740617404,88.9437123626,-0.0741497906724,0.0471998012774,-0.996129503279,-0.282441720605,0.956985775833,0.0663694155097],[-22.0711945448,9.37147714186,123.579394577,-0.0463134082652,0.0604335302866,-0.997097215236,0.0840787347894,0.994862112947,0.0563927528869]]},{"t":2.95,"cam":[0.396768864073,-0.0722104294347,-0.437014075425,-69.8668317339,27.7105931375,1.0],"h":[[-14.0,6.60769713398,0.0,-0.122500621476,-0.190666261376,-0.973981506247,-0.130498685937,0.975946595123,-0.17463772913],[-36.0021781642,7.26319870025,29.4401597257,-0.063057130461,-0.162541373023,-0.984684772074,-0.32936870971,0.934757679392,-0.133207859687],[-58.6507234862,7.90199564594,57.9258206151,-0.0959925627152,0.0155923216869,-0.995259919522,-0.323051425881,0.945264399272,0.0459672895034],[-23.7731295458,9.97244064422,89.7705480922,-0.0776658077194,0.0570052691578,-0.995348392072,-0.336826910147,0.938160794293,0.080012228145]]},{"t":3.3,"cam":[0.169868994562,0.286537012999,-0.137062682142,-106.553898386,23.8781280164,1.0],"h":[[-17.0453381247,6.73779034033,-20.1044546375,-0.106194524352,-0.338449217871,-0.934973181391,-0.155708369357,0.934350106181,-0.3205382704],[-38.8612584202,8.14058724759,9.55683933153,-0.0602872357064,-0.336589199526,-0.939719724159,-0.237008480299,0.919336084202,-0.314083021748],[-61.0103251079,8.99820239993,38.5330054754,-0.0270969945955,-0.259119271631,-0.965465150046,-0.320905492633,0.916955024901,-0.237093119063],[-25.3806445915,10.5872444431,69.0038537376,-0.0962117161646,0.0503007095343,-0.994089102794,-0.361585659391,0.928726876147,0.0819890263712]]},{"t":4.1,"cam":[-0.339069539437,1.00748194836,0.472896501864,-152.908607717,8.45171478695,1.00798816568],"h":[[-24.9011180203,6.76930337295,-66.8578356199,-0.0896518493658,-0.252125353466,-0.963532745704,-0.372060132846,0.905868709637,-0.202418226569],[-45.8929115397,8.72641680562,-36.1975226113,-0.122074300888,-0.158290642383,-0.97981729807,-0.261724426799,0.957393162521,-0.122060053969],[-67.5772566511,10.4100815584,-6.53530724907,-0.118946292713,-0.18511838495,-0.975491139377,-0.179044825994,0.970359478521,-0.162312762066],[-30.8537436698,12.4661506207,22.9229664852,-0.0648406873635,-0.191604127878,-0.979328108165,-0.320824807825,0.93329295755,-0.161355812016]]},{"t":5.2,"cam":[-0.87521071434,1.60176136494,1.00739850998,-162.908421143,4.8841962354,1.17218934911],"h":[[-41.0201277724,8.98297620324,-133.116668168,-0.138277516488,-0.204998432295,-0.968945288027,-0.535343343913,0.838572034881,-0.10101706016],[-58.7692315484,9.49851756416,-99.4969411584,-0.107957247134,-0.242277372711,-0.964181988768,-0.477490053183,0.863297628427,-0.163463922209],[-78.1877025433,9.9954284756,-68.0754229403,-0.106005680155,-0.236764716225,-0.965766672093,-0.397084219427,0.900516696923,-0.177182959806],[-40.4426789657,12.6815093263,-40.0353798823,-0.114142783549,-0.200179634807,-0.9730876316,-0.272277829496,0.948288016944,-0.16313988012]]},{"t":6.3,"cam":[-1.09838902944,1.79868121164,1.19868149764,-163.132305689,4.4016993461,1.29911242604],"h":[[-64.1989792952,11.5393939629,-199.191430188,-0.293498177179,-0.119769209924,-0.948427201395,-0.506473257867,0.860917836184,0.0480137314258],[-78.3451046749,11.51141035,-163.53667881,-0.237455829054,-0.15653085432,-0.958703719036,-0.498832692392,0.866512908307,-0.0179255331387],[-94.3130964067,11.8126885179,-129.594447268,-0.203639160422,-0.158002920466,-0.966212279712,-0.46195559283,0.885632095128,-0.0474639055781],[-53.69895301,13.6215444918,-103.901725447,-0.116640573623,-0.214261453541,-0.969787093187,-0.487878518174,0.862879196009,-0.131962284761]]}]''')

FAILS = []


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


def method(src, name):
    m = re.search(r"\n    (?:private )?static [\w\[\]<>]+ " + name + r"\(", src)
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


STUBS = r'''
import java.util.ArrayList;
import java.util.List;
class PoseLast { Object pose() { return null; } }
class PoseStack { PoseLast last() { return new PoseLast(); } }
class GuiGraphics { void enableScissor(int a, int b, int c, int d) {} void disableScissor() {} PoseStack pose() { return new PoseStack(); } }
class Font {}
class ThreatCanvas {
    static long draws, bad;
    float alpha = 1;
    ThreatCanvas(Object m, float px) {}
    void begin() {} void end() {} void push() {} void pop() {}
    void translate(double x, double y) { ok(x); ok(y); } void rotate(double d) { ok(d); } void scale(double s) { ok(s); }
    static void ok(double v) { if (!Double.isFinite(v)) bad++; }
    void fill(double[] p, int rgb, float al) { draws++; for (double v : p) ok(v); ok(al); }
    void line(double x1, double y1, double x2, double y2, double w, int rgb, float al) { draws++; ok(x1); ok(y1); ok(x2); ok(y2); ok(w); ok(al); }
    void stroke(double[] p, boolean closed, double w, int rgb, float al) { draws++; for (double v : p) ok(v); ok(w); }
    static double[] circle(double cx, double cy, double rx, double ry) {
        double[] o = new double[48];
        for (int k = 0; k < 24; k++) { double a = k / 24.0 * Math.PI * 2; o[2 * k] = cx + rx * Math.cos(a); o[2 * k + 1] = cy + ry * Math.sin(a); }
        return o;
    }
}
'''


def main():
    src = JAVA.read_text(encoding="utf-8")
    icons = ICONS.read_text(encoding="utf-8")
    html = PREVIEW.read_text(encoding="utf-8")
    body = "\n".join(method(src, n) for n in METHODS)
    consts = "\n".join(l for l in src.split("\n") if re.match(r"\s+static final (double|int)(\[\]|\[\]\[\])? (FRONT_|ZONE_LEN|LOST_LEN|W = )", l))
    fields = "\n".join(l for l in src.split("\n") if "frontSig, frontXs" in l)
    ease = "\n".join(l for l in icons.split("\n") if re.match(r"\s+static double (seg|ease)\(", l))

    # source contract
    cut = "\n".join(method(src, n) for n in METHODS[:21])
    check("->" not in cut and not re.search(r"new [\w.<>]+\([^)]*\)\s*\{", cut), "no lambdas or anonymous classes in the cut's render path")
    check(re.search(r"FRONT_H = 92, FRONT_LEN = 6.4", src) is not None, "band 92 px tall, 6.4 s long (matches the other cut-ins)")
    check(len(re.findall(r"\{[^{}]*\}", re.search(r"FRONT_WING = \{(.*?)\};", src).group(1))) == 4 and ", 1}}" in re.search(r"FRONT_WING = .*", src).group(0), "four helicopters, the last a Mi-8 (user: a transport behind)")
    check("FRONT_FLARES" in src and "frontFlares(c, t, cam, cx, mid, true)" in src, "flare salvoes drawn (user: they dump flares)")
    for name in ["FRONT_TURNS", "FRONT_OVER", "FRONT_WING", "FRONT_FLARES", "FRONT_CAM", "FRONT_SMOKE"]:
        jv = re.findall(r"-?\d*\.?\d+", re.search(name + r" = \{(.*?)\};", src).group(1).replace("/ 800.0", "/800").replace("/ 700.0", "/700"))
        jsm = re.search("const " + name + r" = \[(.*?)\];", html)
        js = re.findall(r"-?\d*\.?\d+", jsm.group(1).replace("'hind'", "0").replace("'hip'", "1").replace("/ 800", "/800").replace("/ 700", "/700")) if jsm else []
        check([float(x) for x in jv] == [float(x) for x in js], name + " is the same in the preview and in Java")
    check("FRONT_PASS = 2.95" in src and "const FRONT_PASS = 2.95" in html, "the pass at 2.95 s in both")

    harness = STUBS + "public class FrontHarness {\n" + consts + "\n    static double frontAt = 0;\n" + fields + "\n" + ease + "\n" + body + r'''
    static void text(GuiGraphics g, Font f, String s, double x, double y, double size, int rgb, float al, int align, double track) { ThreatCanvas.ok(x); ThreatCanvas.ok(y); }
    static String decode(String s, double t, double d) { return s; }
    static void cutTitle(GuiGraphics g, Font font, ThreatCanvas c, double t, double cx, double bw, double y, double bh, double top, double h, float al, double edge, String sub, String title) {}
    public static void main(String[] a) {
        double[][] gold = GOLD;
        double worstCam = 0, worstPose = 0;
        for (double[] row : gold) {
            double t = row[0];
            double[] cam = frontCamAt(t);
            for (int k = 0; k < 6; k++) worstCam = Math.max(worstCam, Math.abs(cam[k] - row[1 + k]));
            for (int i = 0; i < 4; i++) {
                double[] p = frontPose(t, i);
                for (int k = 0; k < 9; k++) worstPose = Math.max(worstPose, Math.abs(p[k] - row[7 + 9 * i + k]));
            }
        }
        System.out.println("cam " + worstCam + " pose " + worstPose);
        double step = 0, turn = 0; boolean swap = false;
        for (int i = 0; i < 4; i++) {
            double[] prev = frontPose(0, i);
            for (int f = 1; f <= 384; f++) {
                double[] p = frontPose(f / 60.0, i);
                step = Math.max(step, Math.sqrt(sq(p[0] - prev[0]) + sq(p[1] - prev[1]) + sq(p[2] - prev[2])));
                double df = Math.acos(Math.min(1, p[3] * prev[3] + p[4] * prev[4] + p[5] * prev[5])), du = Math.acos(Math.min(1, p[6] * prev[6] + p[7] * prev[7] + p[8] * prev[8]));
                turn = Math.max(turn, Math.toDegrees(df + du));
                prev = p;
            }
        }
        for (int f = 0; f <= 384; f++) {   // the wingmen stay on the lead's left the whole way
            double t = f / 60.0;
            double[] l = frontPose(t, 0), w1 = frontPose(t, 2);
            double[] side = {l[4] * l[8] - l[5] * l[7], l[5] * l[6] - l[3] * l[8], l[3] * l[7] - l[4] * l[6]};
            double d = (w1[0] - l[0]) * side[0] + (w1[2] - l[2]) * side[2];
            if (f == 0) swap = d > 0; else if ((d > 0) != swap) { swap = true; System.out.println("side flip at " + t); }
        }
        GuiGraphics g = new GuiGraphics();
        for (int f = 0; f <= 400; f++) { frontAt = 0; frontCut(g, new Font(), f / 60.0, 640, .5f); }
        System.out.println("step " + step + " turn " + turn + " draws " + ThreatCanvas.draws + " bad " + ThreatCanvas.bad);
    }
}
'''
    gold = "new double[][]{" + ",".join("{" + ",".join(repr(x) for x in [r["t"]] + r["cam"] + [v for h in r["h"] for v in h]) + "}" for r in GOLDEN) + "}"
    harness = harness.replace("GOLD;", gold + ";")
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="contest-front-") as d:
        work = Path(d)
        (work / "FrontHarness.java").write_text(harness, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", str(work / "out"), str(work / "FrontHarness.java")], check=True)
        out = subprocess.run([java, "-cp", str(work / "out"), "FrontHarness"], check=True, capture_output=True, text=True).stdout
    print(out.strip())
    nums = dict(re.findall(r"(\w+) ([0-9.E-]+)", out))
    check(float(nums["cam"]) < 1e-6, "camera matches the preview at 9 times")
    check(float(nums["pose"]) < 1e-6, "all four helicopters' position and attitude match the preview")
    check(float(nums["step"]) < 1.4, "no jumps: the most any helicopter moves in a frame is its speed (< 1.4 m at 60 Hz)")
    check(float(nums["turn"]) < 3, "attitude never snaps (< 3 deg nose + rotor axis per frame)")
    check("side flip" not in out, "wingmen keep to one side of the lead (the old cut flipped them as it passed)")
    check(int(nums["draws"]) > 10000 and int(nums["bad"]) == 0, "the whole cut draws at 60 Hz with only finite coordinates")
    print("ALL PASS" if not FAILS else "FAILED: %d" % len(FAILS))
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()
