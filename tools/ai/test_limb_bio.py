"""Java 17 headless checks for limb physics and the optional Stalker driver.

Run from any directory. Uses actual production sources and leaves no generated classes.
The separate historical test_limb.py source audits are unchanged.
"""
import json
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[2]
CASES = (
    "LimbMountTest", "LimbJointMotionTest", "CapsuleBoxTest", "LimbInstinctTest",
    "StalkerGunAimTest", "StalkerBrainTest", "StalkerSensorTest", "StalkerPathTest", "CrawlSimTest",
    "TentacleWheelTest", "TentacleIkTest", "TentacleIk2Test", "MovingPoseTest",
    "SlideTest", "JointSmoothTest", "ClawGuideTest", "ClawRouteTest", "ToolPoseTest",
    "StationRulesTest",
)
JAVA = ["-Xmx192m", "-XX:ActiveProcessorCount=2", "-Duser.language=en", "-Dfile.encoding=UTF-8"]


def check_cues():
    """Check local resource paths, Vorbis identification and exact charge cue duration."""
    assets = ROOT / "src/main/resources/assets/radaraddon"
    sounds = json.loads((assets / "sounds.json").read_text(encoding="utf-8-sig"))
    for cue in ("servo_loop", "alert_pulse", "claw_scrape", "charge_hiss", "slam_impact", "crippled_spark"):
        paths = sounds[f"stalker.{cue}"]["sounds"]
        expected = f"radaraddon:stalker/{cue}"
        if expected not in [item if isinstance(item, str) else item["name"] for item in paths]:
            raise ValueError(f"Missing sound registration for {expected}")
        data = (assets / f"sounds/stalker/{cue}.ogg").read_bytes()
        ident = data.index(b"\x01vorbis")
        channels = data[ident + 11]
        rate = int.from_bytes(data[ident + 12:ident + 16], "little")
        end = data.rindex(b"OggS")
        samples = int.from_bytes(data[end + 6:end + 14], "little")
        if not data.startswith(b"OggS") or not data[end + 5] & 4 or channels != 1 or rate != 48000 or samples <= 0:
            raise ValueError(f"Invalid Vorbis stream for {cue}")
        if cue == "charge_hiss" and samples != rate // 5:
            raise ValueError(f"{cue} must match the four-tick warning")
    print("PASS six mono Vorbis cues and 0.2 s telegraph")


def run():
    check_cues()
    sources = [ROOT / "tools/ai/limb" / f"{name}.java" for name in CASES]
    with TemporaryDirectory(prefix="limb-bio-") as out:
        result = subprocess.run(["javac", *("-J" + opt for opt in JAVA), "-encoding", "UTF-8",
                                 "-proc:none", "-sourcepath", "src/main/java", "-d", out,
                                 *map(str, sources)], cwd=ROOT)
        if result.returncode:
            return result.returncode
        failed = []
        for source in sources:
            pkg = re.search(r"^package\s+([\w.]+);", source.read_text(encoding="utf-8-sig"), re.M)
            cls = (pkg[1] + "." if pkg else "") + source.stem
            result = subprocess.run(["java", *JAVA, "-cp", out, cls], cwd=ROOT, text=True,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT, encoding="utf-8", errors="replace")
            if result.returncode:
                failed.append(cls)
                print("FAIL", cls, result.stdout)
            else:
                print("PASS", source.stem, result.stdout.strip().split("\n")[-1])
        print(f"{len(CASES) - len(failed)}/{len(CASES)} Java suites passed")
        return int(bool(failed))


if __name__ == "__main__":
    raise SystemExit(run())
