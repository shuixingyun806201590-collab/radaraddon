#!/usr/bin/env python3
"""Compile exact target-policy production sources against genuine Minecraft/Forge APIs.

Only unavailable project sibling signatures are facades; no Minecraft/Forge type is generated.
This is a focused API compile, not ForgeGradle/reobf/seal or a game runtime.
"""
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


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    reference = json.loads((HERE.parent / "ifv8_combat_20261213/evidence/api-command.json").read_text())
    javac = reference[0]
    cp = reference[reference.index("-cp") + 1]
    jars = [Path(path) for path in cp.split(os.pathsep)]
    if not Path(javac).is_file() or not all(path.is_file() for path in jars):
        raise SystemExit("Genuine MC/Forge/JDK files missing; no replacement API compilation")
    spec = importlib.util.spec_from_file_location("target_api_facades", HERE.parent / "ifv8_combat_20261213/compile_facades.py")
    facade = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(facade)
    names = ("RadarAddonMod", "IffRegistry", "ai/ship/core/ShipCores", "campaign/CampaignIntel", "compat/taov/TaovAllyIff", "vs2/VsPhysics")
    facade.SOURCES = {name: facade.SOURCES[name] for name in names}
    facade.SOURCES["campaign/soldier/SoldierMob"] = """public abstract class SoldierMob extends net.minecraft.world.entity.PathfinderMob {
public SoldierMob(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> type,net.minecraft.world.level.Level level){super(type,level);}
public abstract int side();
}"""
    facade.SOURCES["campaign/soldier/FriendlySoldier"] = """public final class FriendlySoldier extends SoldierMob {
public FriendlySoldier(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> type,net.minecraft.world.level.Level level){super(type,level);}
public int side(){return SoldierSide.FRIENDLY;} public java.util.UUID owner(){return null;}
}"""
    production = [BASE / "ai/ground/ifv" / (name + ".java") for name in (
        "GroundIfvTargets", "GroundIfvTarget", "GroundIfvTargetRef", "GroundIfvTargetProvider",
        "GroundIfvTargetBody", "GroundIfvTargetWorld", "GroundIfvInfantry")]
    production.append(BASE / "campaign/soldier/SoldierSide.java")
    before = {str(path.relative_to(ROOT)): digest(path) for path in production}
    report = {"scope": __doc__.strip(), "production_classes": len(production), "production_sources": before,
              "dependencies": [{"path": str(path), "sha256": digest(path)} for path in jars], "javac": javac}
    with tempfile.TemporaryDirectory(prefix="creative-target-api-") as directory:
        work = Path(directory)
        declarations = facade.write(work / "declarations")
        empty = work / "empty"; empty.mkdir()
        classes = work / "classes"; classes.mkdir()
        command = [javac, "--release", "17", "-proc:none", "-implicit:none", "-encoding", "UTF-8",
                   "-sourcepath", str(empty), "-cp", cp, "-d", str(classes)]
        result = subprocess.run(command + [str(path) for path in production + declarations], text=True, capture_output=True)
        report["compile_exit"] = result.returncode
        report["compiler_output"] = result.stdout + result.stderr
        report["declarations"] = {str(path.relative_to(work)): digest(path) for path in declarations}
        report["unchanged"] = all(digest(ROOT / path) == sha for path, sha in before.items())
    evidence = HERE / "evidence"; evidence.mkdir(exist_ok=True)
    (evidence / "api-result.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({key: report[key] for key in ("compile_exit", "production_classes", "unchanged")}))
    print(report["compiler_output"], end="")
    raise SystemExit(result.returncode if report["unchanged"] else 1)


if __name__ == "__main__":
    main()
