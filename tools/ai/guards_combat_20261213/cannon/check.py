#!/usr/bin/env python3
"""Actual GroundGuardCannon entry + complete GroundGunnery and FireControlSolver, with a controlled native port boundary."""
from pathlib import Path
import argparse,hashlib,importlib.util,json,os,shutil,subprocess
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def main():
    ap=argparse.ArgumentParser();ap.add_argument('--reference-command',type=Path,required=True);a=ap.parse_args()
    prior=json.loads(a.reference_command.read_text());javac=Path(prior[0]);java=javac.with_name('java')
    cp=os.pathsep.join(p for p in prior[prior.index('-cp')+1].split(os.pathsep) if Path(p).is_file() and 'signatures' not in p and 'interface-only' not in p)
    build=HERE/'build';evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    if build.exists():shutil.rmtree(build)
    for d in ['classes','empty','boundary']:(build/d).mkdir(parents=True)
    spec=importlib.util.spec_from_file_location('cannon_boundaries',HERE/'cannon_boundaries.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
    boundaries=m.write(build/'boundary')
    files=['ai/ground/guards/GroundGuardCannon.java','ai/ground/guards/GroundGuardGun.java','ai/ground/guards/GroundGuardRules.java',
           'ai/ground/gun/GroundGunnery.java','ai/ground/gun/GroundGunFrame.java','ai/ground/gun/GroundGunSpec.java','ai/ground/gun/GroundGunHold.java',
           'ai/ground/gun/GroundTurretPort.java','ai/ground/ifv/GroundIfvTarget.java']
    sources=[BASE/p for p in files]+sorted((BASE/'firecontrol').glob('*.java'))
    before={str(p.relative_to(ROOT)):digest(p) for p in sources}
    cmd=[javac,'--release','17','-proc:none','-implicit:none','-sourcepath',build/'empty','-cp',cp,'-d',build/'classes',*sources,*boundaries,HERE/'GuardCannonChecks.java']
    compile=subprocess.run(list(map(str,cmd)),cwd=ROOT,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'javac.log').write_text(compile.stdout)
    if compile.returncode:raise SystemExit(compile.stdout)
    run=subprocess.run([str(java),'-cp',str(build/'classes')+os.pathsep+cp,'com.yourname.radaraddon.ai.ground.guards.GuardCannonChecks'],cwd=ROOT,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'behavior.log').write_text(run.stdout);print(run.stdout)
    report={'compileExit':compile.returncode,'runExit':run.returncode,'completeProductionClasses':len(sources),'sourceSha256':before,
            'sourcesUnchanged':all(digest(ROOT/p)==h for p,h in before.items()),
            'boundary':'Full N90M cannon entry, complete GroundGunnery/Frame/Spec/Hold/Port and six FireControl classes. Actual MC Vec3/BlockPos/CompoundTag and compressed NBT. External native turret/ownership/world are declared controllable observations; no actual CBC shot, VS motion or assembly is simulated or claimed.'}
    (evidence/'result.json').write_text(json.dumps(report,indent=2)+'\n')
    (evidence/'command.json').write_text(json.dumps(list(map(str,cmd)),indent=2)+'\n')
    raise SystemExit(run.returncode or (0 if report['sourcesUnchanged'] else 1))
if __name__=='__main__':main()
