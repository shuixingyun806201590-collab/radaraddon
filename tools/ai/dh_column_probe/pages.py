"""Run the 2.4.5-b packed-page regression and paired SQLite benchmark after compileJava."""
from pathlib import Path
import argparse, hashlib, os, shutil, subprocess, tempfile

p = argparse.ArgumentParser()
p.add_argument("dh", type=Path)
p.add_argument("classpath", type=Path)
a = p.parse_args()
jar = a.dh.resolve()
if hashlib.sha256(jar.read_bytes()).hexdigest() != "e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2":
    raise SystemExit("Use the 2.4.5-b fixture build")
here = Path(__file__).resolve().parent
root = here.parents[2]
with tempfile.TemporaryDirectory(prefix="page-test-") as tmp:
    work = Path(tmp)
    cp = os.pathsep.join([tmp, str(jar), str(root/"build/classes/java/main"), a.classpath.read_text().strip()])
    shutil.copy(here/"PageBench.java.txt", work/"PageBench.java")
    src = root/"src/main/java/com/yourname/radaraddon/dhground"
    subprocess.run(["javac","-proc:none","-encoding","UTF-8","-cp",cp,"-d",tmp,"PageBench.java",
                    str(here/"FlightChecks.java"), str(here/"Probe.java"),str(here/"AirTest.java"), str(src/"DhGroundObjectDhPage.java"),
                    str(src/"DhGroundObjectDhAccess.java"),str(src/"DhGroundObjectFlightScan.java")], cwd=work,check=True)
    subprocess.run(["java","-ea","-cp",cp,"FlightChecks"],cwd=work,check=True,timeout=20)
    subprocess.run(["java","-Xmx768m","-ea","-XX:ActiveProcessorCount=4","-cp",cp,"PageBench"],
                   cwd=work,check=True,timeout=90)
