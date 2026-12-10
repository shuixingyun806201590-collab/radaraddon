#!/usr/bin/env python3
"""Run the independent actual service/adapter reconnect check with official DH interfaces."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "server"))
from fixtures import COMMON, BEHAVIOR


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--minecraft-classpath", required=True, type=Path)
    parser.add_argument("--dh-jar", required=True, type=Path)
    parser.add_argument("--case", choices=("normal", "poison"), default="normal")
    args = parser.parse_args()
    repo = HERE.parents[3]
    base = repo / "src/main/java/com/yourname/radaraddon"
    production = [base / "dh" / name for name in (
        "DhConfig.java", "DhPoiServer.java", "DhPoiPrepareBackend.java", "DhPoiChunkRequest.java",
        "DhPoiGenerationGate.java", "DhPoiGenerationPermit.java", "DhPoiWorld.java", "DhPoiWatch.java",
        "DhPoiUpdates.java", "DhPoiUpdate.java", "DhPoiDhAccess.java", "DhPoiDhBridge.java",
        "DhPoiPublishHandle.java", "DhPoiPublishState.java")]
    production += [base / "dhground" / ("DhGroundObjectPrepare" + name + ".java")
                   for name in ("Backend", "Queue", "Entry", "Key")]
    print("Boundaries: actual production service/adapter/scheduler; MC/Forge/project fixtures; official DH API interfaces with controlled proxies.", flush=True)
    for name in ("DhPoiServer.java", "DhPoiDhAccess.java"):
        source = base / "dh" / name
        print(name + " sha256=" + hashlib.sha256(source.read_bytes()).hexdigest(), flush=True)
    print("DH jar sha1=" + hashlib.sha1(args.dh_jar.read_bytes()).hexdigest(), flush=True)
    with tempfile.TemporaryDirectory(prefix="dh-poi-review-restart-") as temp:
        root = Path(temp)
        sources = list(production)
        for name, content in (COMMON | BEHAVIOR).items():
            source = root / "fixtures" / name
            source.parent.mkdir(parents=True, exist_ok=True)
            source.write_text(content)
            sources.append(source)
        sources.append(HERE / "FastServerRestartCheck.java")
        classes = root / "classes"
        classes.mkdir()
        cp = args.minecraft_classpath.read_text().strip() + os.pathsep + str(args.dh_jar)
        compiled = subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                                   "-cp", cp, "-d", str(classes), *map(str, sources)], text=True, capture_output=True, timeout=60)
        if compiled.returncode:
            print(compiled.stdout + compiled.stderr)
            raise SystemExit(compiled.returncode)
        print("Compilation exit=0", flush=True)
        result = subprocess.run(["java", "-ea", "-cp", str(classes) + os.pathsep + cp,
                                 "com.yourname.radaraddon.dh.FastServerRestartCheck", args.case], timeout=20)
        print("Behavior exit=" + str(result.returncode), flush=True)
        raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
