#!/usr/bin/env python3
"""Run actual DH POI service/scheduler behavior, then compile against the actual MC API."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True
from fixtures import BEHAVIOR, COMMON, REAL_API_PROJECT


def write_fixtures(root: Path, definitions: dict[str, str]) -> list[Path]:
    result = []
    for name, source in definitions.items():
        target = root / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(source, encoding="utf-8")
        result.append(target)
    return result


def invoke(command: list[str], timeout: int = 60) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(command, text=True, capture_output=True, timeout=timeout)
    if result.returncode:
        raise SystemExit(result.stdout + result.stderr)
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--minecraft-classpath", required=True, type=Path)
    parser.add_argument("--report", type=Path)
    parser.add_argument("--regression", choices=("grace", "border"), help="Run only a regression reproducer")
    args = parser.parse_args()
    here = Path(__file__).resolve().parent
    repo = here.parents[3]
    java = shutil.which("java")
    if not java:
        raise SystemExit("Java with jdk.compiler is required")
    minecraft_cp = args.minecraft_classpath.read_text(encoding="utf-8").strip()
    source_root = repo / "src/main/java/com/yourname/radaraddon"
    production = [source_root / "dh" / name for name in (
        "DhConfig.java", "DhPoiServer.java", "DhPoiPrepareBackend.java", "DhPoiChunkRequest.java",
        "DhPoiGenerationGate.java", "DhPoiGenerationPermit.java", "DhPoiWorld.java", "DhPoiWatch.java",
        "DhPoiUpdates.java", "DhPoiUpdate.java", "DhPoiDhAccess.java", "DhPoiDhBridge.java",
        "DhPoiPublishHandle.java", "DhPoiPublishState.java")]
    production += [source_root / "dhground" / ("DhGroundObjectPrepare" + name + ".java")
                   for name in ("Backend", "Queue", "Entry", "Key")]
    with tempfile.TemporaryDirectory(prefix="dh-native-poi-server-") as temp:
        root = Path(temp)
        fixtures = write_fixtures(root / "behavior-fixtures", COMMON | BEHAVIOR)
        classes = root / "behavior-classes"
        classes.mkdir()
        compiler = [java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17"]
        invoke([*compiler, "-cp", minecraft_cp, "-d", str(classes), *map(str, production + fixtures),
                str(here / "DhPoiServerTest.java")])
        result = invoke([java, "-ea", "-cp", str(classes) + os.pathsep + minecraft_cp,
                         "com.yourname.radaraddon.dh.DhPoiServerTest", *([args.regression] if args.regression else [])])
        print(result.stdout, end="")
        if args.regression:
            return
        real_fixtures = write_fixtures(root / "real-api-fixtures", COMMON | REAL_API_PROJECT)
        real_classes = root / "real-api-classes"
        real_classes.mkdir()
        invoke([*compiler, "-cp", minecraft_cp, "-d", str(real_classes), *map(str, production + real_fixtures)])
        print("PASS actual Minecraft 1.20.1 Mojmap server API compilation (18 production sources)")
        report = {
            "behavioral_checks": "PASS",
            "output": result.stdout.splitlines(),
            "actual_minecraft_api_compilation": "PASS (18 actual production sources; Forge and project boundaries are fixtures)",
            "source_target": 17,
            "release_17_api_symbols": "NOT_RUN: host JDK lacks Java 17 ct.sym",
            "production_sha256": {str(path.relative_to(repo)): hashlib.sha256(path.read_bytes()).hexdigest() for path in production},
            "boundaries": ["Behavioral Minecraft futures/tickets, Forge events/config and VS helpers are controlled fixtures",
                           "DH bridge implementations are controlled; actual optional adapter and publication state run",
                           "Real API compiler pass uses no net.minecraft fixture",
                           "Forge boot, whole-mod reobf/seal, real DH database/network/rendering, VS and multiplayer game behavior were not run"],
        }
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
