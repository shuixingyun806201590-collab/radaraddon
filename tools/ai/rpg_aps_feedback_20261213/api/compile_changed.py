#!/usr/bin/env python3
"""Compile the six changed production classes against real MC/Forge APIs.

Reuses the prior verified Forge signature overlay and sibling declaration output.
This is an API check, not a native game run, ForgeGradle build, or deployment.
"""
import argparse, hashlib, json, os, subprocess
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
PREFIX = Path("src/main/java/com/yourname/radaraddon")
FILES = [
    "bread/fx/BreadCombatEffects.java",
    "bread/rpg/BreadRpgTerminal.java",
    "bread/hardkill/BreadApsEngage.java",
    "bread/hardkill/BreadApsBlockEntity.java",
    "bread/hardkill/BreadApsLauncherBlock.java",
    "bread/hardkill/BreadApsContraptionDevice.java",
]
def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--reference-command", type=Path, required=True)
    ap.add_argument("--network-overlay", type=Path, required=True, help="Official Forge Connection signatures overlay; see independent/helper-api")
    args = ap.parse_args()
    prior = json.loads(args.reference_command.read_text())
    javac = Path(prior[0])
    references = Path(prior[prior.index("-d") + 1])
    cp = str(args.network_overlay) + os.pathsep + prior[prior.index("-cp") + 1] + os.pathsep + str(references)
    build = HERE / "build"
    evidence = HERE / "evidence"
    for d in (build / "classes", build / "empty", build / "declarations", evidence):
        d.mkdir(parents=True, exist_ok=True)
    declarations = []
    signatures = {
        "BreadMissileVsSafety": "public static native boolean isOwnShipBlast(net.minecraft.world.entity.Entity entity, net.minecraft.world.phys.Vec3 pos);",
        "destruction.BlastWorldPoint": "public static native net.minecraft.world.phys.Vec3 worldOrNull(net.minecraft.world.level.Level level, net.minecraft.world.phys.Vec3 local);",
        "bread.block.SingleUsePanel": "public static native boolean consume(net.minecraft.world.level.Level world, net.minecraft.core.BlockPos pos);",
    }
    for name, declaration in signatures.items():
        full = "com.yourname.radaraddon." + name
        package, simple = full.rsplit(".", 1)
        p = build / "declarations" / (full.replace(".", "/") + ".java")
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text("package " + package + ";\npublic final class " + simple + " { " + declaration + " }\n")
        declarations.append(p)
    vs_reference = references.parent / "facades/com/yourname/radaraddon/vs2/VsPhysics.java"
    vs = vs_reference.read_text()
    if "viewerPosition(" not in vs:
        i = vs.rfind("}")
        vs = vs[:i] + "\npublic static native net.minecraft.world.phys.Vec3 viewerPosition(net.minecraft.world.entity.player.Player viewer);\n" + vs[i:]
    path = build / "declarations/com/yourname/radaraddon/vs2/VsPhysics.java"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(vs)
    declarations.append(path)
    prod = [ROOT / PREFIX / name for name in FILES]
    before = {str(p.relative_to(ROOT)): digest(p) for p in prod}
    command = [str(javac), "--release", "17", "-proc:none", "-implicit:none", "-encoding", "UTF-8",
               "-sourcepath", str(build / "empty"), "-cp", cp, "-d", str(build / "classes"),
               *map(str, prod), *map(str, declarations)]
    run = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (evidence / "javac.log").write_text(run.stdout)
    (evidence / "command.json").write_text(json.dumps(command, indent=2) + "\n")
    report = {
        "compileExitCode": run.returncode,
        "productionClasses": len(prod),
        "productionSha256": before,
        "sourcesUnchangedDuringCompile": all(digest(ROOT / p) == h for p, h in before.items()),
        "referenceCommand": str(args.reference_command),
        "referenceClasses": str(references),
        "networkSignatureOverlay": {"path": str(args.network_overlay), "sha256": digest(args.network_overlay), "scope": "Forge public listener.connection AT and native Connection.channel declaration only; no new method bodies."},
        "declarationBoundaries": [*signatures, "vs2.VsPhysics and existing sibling/registration/Create declarations"],
        "engineBoundary": "MC 1.20.1 actual jar; Forge 47.2 actual jar with previously source-verified signature-only augmentation.",
        "notValidated": ["ForgeGradle reobf/seal", "native VS/Create/VMOD/Mixin behavior", "in-game visuals/audio"],
    }
    (evidence / "result.json").write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps({k: report[k] for k in ("compileExitCode", "productionClasses", "sourcesUnchangedDuringCompile")}))
    if run.returncode:
        print(run.stdout[:6000])
    raise SystemExit(run.returncode or (0 if report["sourcesUnchangedDuringCompile"] else 1))
if __name__ == "__main__":
    main()
