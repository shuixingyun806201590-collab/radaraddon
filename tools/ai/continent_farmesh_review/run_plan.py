"""Run PlanCheck on JDK 17 with a named Forge 1.20.1 compile classpath (raw path list or -cp argfile)."""
import argparse
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("classpath", type=Path, help="absolute Forge named compileClasspath entries")
    args = parser.parse_args()
    cp = args.classpath.read_text(encoding="utf-8-sig").strip()
    for prefix in ("-cp", "-classpath", "--class-path"):
        if cp.startswith(prefix):
            cp = cp[len(prefix):].strip()
            break
    cp = cp.strip('"')
    with TemporaryDirectory(prefix="plancheck-") as temp:
        work = Path(temp)
        options = work / "named.args"
        paths = (work.as_posix(), (ROOT / "build/classes/java/main").as_posix(), cp)
        options.write_text('-cp "' + os.pathsep.join(paths).replace(chr(92), "/") + '"', encoding="utf-8")
        files = [SRC / name for name in (
            "campaign/DhGroundPlanLocal.java", "campaign/city/DhGroundPlanMaterials.java",
            "campaign/client/DhGroundPlanAtlas.java", "dhground/client/DhGroundPlan.java")]
        subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-d", work, "@named.args",
                        *files, HERE / "PlanCheck.java"], cwd=work, check=True)
        subprocess.run(["java", "-Xmx96m", "@named.args", "com.yourname.radaraddon.dhground.client.PlanCheck"],
                       cwd=work, check=True)


if __name__ == "__main__":
    main()
