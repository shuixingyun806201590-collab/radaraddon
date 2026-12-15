"""Benchmark direct DH span conversion after compileJava. No world, launcher or database needed."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

root = Path(__file__).resolve().parents[3]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("classpath", type=Path, help="Forge compile classpath, including mapped Minecraft")
args = parser.parse_args()
with tempfile.TemporaryDirectory(prefix="terrain-bench-") as temp:
    work = Path(temp)
    cp = os.pathsep.join([temp, str(root / "build/classes/java/main"), args.classpath.read_text().strip()])
    shutil.copyfile(Path(__file__).with_name("RunBench.java.txt"), work / "RunBench.java")
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", temp,
                    "RunBench.java"], cwd=work, check=True)
    subprocess.run(["java", "-ea", "-Xmx768m", "-XX:ActiveProcessorCount=4", "-cp", cp,
                    "com.yourname.radaraddon.dhground.RunBench"], cwd=work, check=True)
