"""Exercise production air classification with a VS hull and resident terrain fixture."""
import argparse
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

here = Path(__file__).resolve().parent
sys.path.insert(0, str(here.parent))
from test_aam_air_only import method

parser = argparse.ArgumentParser()
parser.add_argument("--checkout", type=Path, default=here.parents[2])
parser.add_argument("--baseline", action="store_true")
args = parser.parse_args()
sources = args.checkout / "src/main/java/com/yourname/radaraddon"


def read(path):
    return (sources / path).read_text(encoding="utf-8")


def production(text, signature, optional=False):
    body = method(text, signature)
    if not body and not optional:
        raise ValueError("Missing production path: " + signature)
    # The small Java fixture provides the Minecraft, VS and JOML boundary types.
    return re.sub(r'(?:net\.minecraft|org\.joml|org\.valkyrienskies)\.(?:[a-z][a-z0-9_]*\.)*', '', body)


check = read("radar/AirTargetCheck.java")
ciws = read("campaign/CampaignCiws.java")
vs = read("vs2/VsPhysics.java")
fixture = (here / "Probe.java.in").read_text(encoding="utf-8")
fields = re.findall(r'^    private static (?:final Map|WeakReference|long fallbackTick).*?;$', check, re.M)
replacements = {
    "AIR": "\n".join(fields + [production(check, "public static boolean isAir("),
                             production(check, "public static boolean isAir(ServerLevel l, long id, AirTargetDiagnostic diagnostic)", True),
                             production(check, "private static boolean hullAir(", True),
                             production(check, "private static boolean usable(", True)]),
    "RULE": production(read("radar/AirTargetRule.java"), "public static boolean air("),
    "CLEARANCE": production(ciws, "public static boolean airborne(ServerLevel l,long id)")
                 + production(ciws, "public static boolean airborne(ServerLevel l,@Nullable AABB box)", True)
                 + production(ciws, "public static boolean airborne(ServerLevel l,@Nullable AABB box,", True),
    "TRANSFORM": production(vs, "public static AABB transformedHullBounds(", True),
}
for key, body in replacements.items():
    fixture = fixture.replace("/*" + key + "*/", body.replace("@Nullable ", ""))
diagnostic_path = sources / "radar/AirTargetDiagnostic.java"
if not diagnostic_path.exists():
    diagnostic_path = here.parents[2] / "src/main/java/com/yourname/radaraddon/radar/AirTargetDiagnostic.java"
diagnostic = diagnostic_path.read_text(encoding="utf-8")
fixture = fixture.replace("com.yourname.radaraddon.radar.AirTargetDiagnostic", "AirTargetDiagnostic")
fixture += diagnostic[diagnostic.index("/**"):].replace("public final class AirTargetDiagnostic", "final class AirTargetDiagnostic")
with tempfile.TemporaryDirectory() as tmp:
    path = Path(tmp) / "Probe.java"
    path.write_text(fixture, encoding="utf-8")
    compiler = ["javac", "--release", "17"] if shutil.which("javac") else [
        "java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17"
    ]
    subprocess.run([*compiler, str(path)], check=True)
    subprocess.run(["java", "-cp", tmp, "Probe", "baseline" if args.baseline else "candidate"], check=True)
