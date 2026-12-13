#!/usr/bin/env python3
"""Complete N90M cannon and gunnery/solver with an observed native turret-port boundary.

The unchanged prior cannon regression runs alongside the new waiting-pose cases.
Minecraft Vec3/BlockPos/NBT are genuine. Native CBC actuation and VS/world observations
are controlled boundaries; no running game, projectile damage or turret physics is claimed.
"""
import argparse
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
BASE = ROOT / "src/main/java/com/yourname/radaraddon"
PREVIOUS = HERE.parent / "guards_combat_20261213/cannon"


def digest(data):
    return hashlib.sha256(data).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline-ref", help="Replace only GroundGuardCannon and GroundGunnery with this ref")
    parser.add_argument("--reference-command", type=Path,
                        default=HERE.parent / "ifv8_combat_20261213/evidence/api-command.json")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    reference = json.loads(args.reference_command.read_text())
    javac = Path(reference[0]); java = javac.with_name("java")
    cp = os.pathsep.join(p for p in reference[reference.index("-cp") + 1].split(os.pathsep)
                        if Path(p).is_file() and "signatures" not in p and "interface-only" not in p)
    if not javac.is_file() or not cp:
        raise SystemExit("Genuine JDK / Minecraft classpath unavailable")
    spec = importlib.util.spec_from_file_location("existing_cannon_boundaries", PREVIOUS / "cannon_boundaries.py")
    boundary = importlib.util.module_from_spec(spec); spec.loader.exec_module(boundary)
    boundary.MOUNT = boundary.MOUNT.replace("public double yaw=90,pitch;", """public double yaw=90,pitch;
 public double commandYaw=Double.NaN,commandPitch=Double.NaN; public boolean applyCommands=true;
 public double[] omega=new double[]{0,0,0};""")
    boundary.MOUNT = boundary.MOUNT.replace("public double[] shipOmega(){return new double[]{0,0,0};}",
                                            "public double[] shipOmega(){return omega;}")
    boundary.MOUNT = boundary.MOUNT.replace("commands++;yaw=y;pitch=p;",
                                            "commands++;commandYaw=y;commandPitch=p;if(applyCommands){yaw=y;pitch=p;}")
    files = ["ai/ground/guards/GroundGuardCannon.java", "ai/ground/guards/GroundGuardGun.java",
             "ai/ground/guards/GroundGuardRules.java", "ai/ground/gun/GroundGunnery.java",
             "ai/ground/gun/GroundGunFrame.java", "ai/ground/gun/GroundGunSpec.java", "ai/ground/gun/GroundGunHold.java",
             "ai/ground/gun/GroundTurretPort.java", "ai/ground/ifv/GroundIfvTarget.java"]
    production = [BASE / name for name in files] + sorted((BASE / "firecontrol").glob("*.java"))
    report = {"scope": __doc__.strip(), "baseline_ref": args.baseline_ref,
              "production_classes": len(production), "production_sources": {}, "results": []}
    with tempfile.TemporaryDirectory(prefix="guard-cannon-hold-") as temporary:
        work = Path(temporary)
        declarations = boundary.write(work / "boundary")
        report["boundaries"] = {str(p.relative_to(work)): digest(p.read_bytes()) for p in declarations}
        empty = work / "empty"; empty.mkdir()
        classes = work / "classes"; classes.mkdir()
        sources = []
        compiled_sources = {}
        for path in production:
            data = path.read_bytes(); relative = path.relative_to(ROOT).as_posix()
            if args.baseline_ref and path.name in ("GroundGuardCannon.java", "GroundGunnery.java"):
                data = subprocess.run(["git", "show", args.baseline_ref + ":" + relative], cwd=ROOT,
                                      check=True, capture_output=True).stdout
                local = work / "baseline" / path.relative_to(BASE)
                local.parent.mkdir(parents=True, exist_ok=True); local.write_bytes(data); sources.append(local)
            else:
                sources.append(path)
            compiled_sources[relative] = sources[-1]
            report["production_sources"][relative] = digest(data)
        command = [str(javac), "--release", "17", "-proc:none", "-implicit:none", "-encoding", "UTF-8",
                   "-sourcepath", str(empty), "-cp", cp, "-d", str(classes)]
        result = subprocess.run(command + list(map(str, sources + declarations + [
            PREVIOUS / "GuardCannonChecks.java", HERE / "GuardCannonHoldChecks.java"])),
            cwd=ROOT, text=True, capture_output=True)
        report["compile"] = {"exit": result.returncode, "output": result.stdout + result.stderr}
        print(report["compile"]["output"], end="")
        if not result.returncode:
            for name in ("GuardCannonChecks", "GuardCannonHoldChecks"):
                result = subprocess.run([str(java), "-ea", "-cp", str(classes) + os.pathsep + cp,
                                         "com.yourname.radaraddon.ai.ground.guards." + name],
                                        cwd=ROOT, text=True, capture_output=True)
                report["results"].append({"suite": name, "exit": result.returncode, "output": result.stdout + result.stderr})
                print(result.stdout + result.stderr, end="")
        report["sources_unchanged"] = all(
            digest(compiled_sources[p].read_bytes()) == value for p, value in report["production_sources"].items())
    output = args.output or HERE / "evidence" / ("baseline.json" if args.baseline_ref else "result.json")
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    raise SystemExit(1 if report["compile"]["exit"] or any(r["exit"] for r in report["results"]) or not report["sources_unchanged"] else 0)


if __name__ == "__main__":
    main()
