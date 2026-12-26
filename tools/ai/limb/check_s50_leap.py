"""S50 rigid-hull regression on the 756-block chassis, after the five limbs detach."""
from pathlib import Path
import subprocess
import tempfile


root = Path(__file__).resolve().parents[3]
cases = [(distance, "flat", None) for distance in (20, 50, 98, 120)]
cases += [(98, terrain, loss) for terrain in ("s50Roof", "s50Drop", "flat")
          for loss in (None, "2@.5", "0@7") if terrain != "flat" or loss]
with tempfile.TemporaryDirectory(prefix="s50-") as out:
    subprocess.run(["javac", "-J-Xmx192m", "-J-XX:ActiveProcessorCount=2", "-encoding", "UTF-8",
                    "-d", out, "-sourcepath", "src/main/java", "tools/ai/limb/core/CoreSim.java"],
                   cwd=root, check=True)
    for distance, terrain, loss in [*cases, (0, "flat", None)]:
        options = ["-DverifyLeap=true"] if distance else ["-DsingleStep=true", "-DrejectLeap=true"]
        command = ["java", "-Xmx192m", "-XX:ActiveProcessorCount=2", "-Dcoarse=true", *options,
                   f"-Dleap={distance or 50}", "-cp", out, "com.yourname.radaraddon.limb.core.CoreSim",
                   "layout=s50", "mass=756000", "lagjit=2", "speed=0", "secs=21", f"terrain={terrain}"]
        if loss:
            command.append(f"lose={loss}")
        result = subprocess.run(command, cwd=root, text=True, stdout=subprocess.PIPE)
        print(terrain, loss or "intact", next(s for s in result.stdout.splitlines() if s.startswith("Leap ")))
        result.check_returncode()
    for flags in (["-DnoCharge=true", "-Dleap=50", "-DrejectLeap=true"],
                  ["-DpitchDeg=-16", "-Dleap=20", "-DverifyLeap=true"],
                  ["-DpitchDeg=-10"], ["-DpitchDeg=-16"], ["-DpitchDeg=-22"]):
        command = ["java", "-Xmx192m", "-XX:ActiveProcessorCount=2", "-Dcoarse=true", *flags,
                   "-cp", out, "com.yourname.radaraddon.limb.core.CoreSim",
                   "layout=s50", "mass=756000", "lagjit=2", "speed=0", "secs=10", "terrain=flat"]
        result = subprocess.run(command, cwd=root, text=True, stdout=subprocess.PIPE, check=True)
        print(*flags, next(s for s in result.stdout.splitlines() if s.startswith(("Leap ", "S50 pitch "))))
    print(f"PASS {len(cases)+1} flights, two launch rejections and three aim poses")
