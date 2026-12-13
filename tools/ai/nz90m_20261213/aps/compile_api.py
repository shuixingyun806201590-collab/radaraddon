#!/usr/bin/env python3
"""Compile the four changed APS classes against the verified real MC/Forge API classpath."""
from pathlib import Path
import argparse, hashlib, json, os, subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
PREFIX = Path('src/main/java/com/yourname/radaraddon')
FILES = ['bread/hardkill/BreadApsBlockEntity.java', 'bread/hardkill/BreadApsEngage.java',
         'bread/hardkill/BreadApsLauncherBlock.java', 'ai/ground/secondary/GroundTankAps.java']

def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()

def main():
    ap = argparse.ArgumentParser(); ap.add_argument('--reference-command', type=Path, required=True); args = ap.parse_args()
    prior = json.loads(args.reference_command.read_text()); old_classes = Path(prior[prior.index('-d') + 1])
    build = HERE / 'build/api'; evidence = HERE / 'evidence'
    for p in [build / 'classes', build / 'empty', build / 'declarations', evidence]: p.mkdir(parents=True, exist_ok=True)
    symbols = {
        'campaign.CampaignGuardAps': 'public static native void reconcile(net.minecraft.server.level.ServerLevel level,long ship,com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity be);',
        'ai.ground.guards.GroundGuardCombat': 'public static native void apsRoundSpent(net.minecraft.server.level.ServerLevel level,long ship,com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity be);',
    }
    declarations = []
    for name, methods in symbols.items():
        full = 'com.yourname.radaraddon.' + name; package, simple = full.rsplit('.', 1)
        p = build / 'declarations' / (full.replace('.', '/') + '.java'); p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text('package ' + package + ';\npublic final class ' + simple + '{' + methods + '}\n'); declarations.append(p)
    sources = [ROOT / PREFIX / name for name in FILES]
    before = {str(p.relative_to(ROOT)): digest(p) for p in sources}
    cp = str(old_classes) + os.pathsep + prior[prior.index('-cp') + 1]
    command = [prior[0], '--release', '17', '-proc:none', '-implicit:none', '-encoding', 'UTF-8',
               '-sourcepath', str(build / 'empty'), '-cp', cp, '-d', str(build / 'classes'), *map(str, sources + declarations)]
    result = subprocess.run(command, cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (evidence / 'api-javac.log').write_text(result.stdout)
    report = {'exit': result.returncode, 'sources': before,
        'sourcesUnchangedDuringCompile': all(digest(ROOT / p) == h for p, h in before.items()),
        'engine': 'Actual Minecraft 1.20.1 Mojmap and Forge 47.2 jars with inherited documented Forge signature overlays',
        'declarationOnlyBoundaries': list(symbols), 'referenceCommand': str(args.reference_command),
        'notValidated': ['Native runtime, full ForgeGradle reobf/seal, actual campaign/guard callback implementations']}
    (evidence / 'api-result.json').write_text(json.dumps(report, indent=2) + '\n')
    (evidence / 'api-command.json').write_text(json.dumps(command, indent=2) + '\n')
    print(json.dumps({'exit': result.returncode, 'productionClasses': len(sources), 'unchanged': report['sourcesUnchangedDuringCompile']}))
    if result.returncode: print(result.stdout[:6000])
    raise SystemExit(result.returncode or (0 if report['sourcesUnchangedDuringCompile'] else 1))

if __name__ == '__main__': main()
