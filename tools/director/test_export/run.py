"""Exercise NativeImage -> DirectorOutput -> assembler input validation on mapped mod classes."""
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
sys.path.insert(0, str(HERE.parent))
from assemble_cut import sources


def run():
    with tempfile.TemporaryDirectory() as temp:
        work = Path(temp)
        deps = (ROOT / "build/director.cp").read_text(encoding="utf-8-sig").strip()
        cp = os.pathsep.join([temp, str(ROOT / "build/classes/java/main"), deps])
        plan = work / "director_plan.json"
        shutil.copy(HERE.parent / plan.name, plan)
        (work / "takes").mkdir()
        shutil.copy(HERE.parent / "take_v2_sample.json", work / "takes")
        subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", temp,
                        HERE / "OutputTest.java"], cwd=temp, check=True)
        subprocess.run(["java", "-Xmx256m", "-cp", cp,
                        "com.yourname.radaraddon.client.director.OutputTest", plan], cwd=temp, check=True)
        root = work / "exports/take_v2_sample"
        data = json.loads((root / "manifest.json").read_text(encoding="utf-8"))
        spec = json.loads(plan.read_text(encoding="utf-8"))
        assert len(sources(spec, data, root.resolve())) == 7
        print("Java manifest -> Python assembler OK")


if __name__ == "__main__":
    run()
