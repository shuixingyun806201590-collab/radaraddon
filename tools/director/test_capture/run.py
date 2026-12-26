"""Run the production recording and event detector, then plan and validate its 60-second fixture."""
from pathlib import Path
import os
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
MODULE = HERE.parents[2] / "src/main/java/com/yourname/radaraddon/client/director"
CACHE = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches"


def main():
    gson = next((CACHE / "modules-2/files-2.1/com.google.code.gson/gson/2.10").glob("*/gson-2.10.jar"))
    classes = ["Actor", "Event", "Fields", "Frame", "Transform", "Writer"]
    sources = [MODULE / f"Capture{cls}.java" for cls in classes]
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-cp", gson, "-d", work, *sources,
                        MODULE / "DirectorSenses.java", HERE / "CaptureTest.java"], check=True)
        subprocess.run(["java", "-Dfile.encoding=UTF-8", "-Xmx128m", "-cp", os.pathsep.join([tmp, str(gson)]),
                        "com.yourname.radaraddon.client.director.CaptureTest", work / "takes"], check=True)
        plan = work / "director_plan.json"
        subprocess.run([sys.executable, "-B", HERE.parent / "plan_director.py", work / "takes/take_60s.json",
                        "-o", plan], check=True)
        subprocess.run([sys.executable, "-B", HERE.parent / "validate_director_plan.py", plan], check=True)


if __name__ == "__main__":
    main()
