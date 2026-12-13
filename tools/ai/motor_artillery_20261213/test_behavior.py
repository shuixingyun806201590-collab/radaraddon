#!/usr/bin/env python3
"""Run actual artillery production code with explicit deterministic engine/project boundaries.

No native Minecraft/Forge/CBC runtime is claimed. The separate API compilation uses
real MC/Forge jars. This suite exercises coordinator, ledger, shared radio scheduling,
scatter and native-insertion results. See tests/README.md for boundary details.
"""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import os
import shutil
import subprocess
import sys

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
SOURCES=[
 'campaign/soldier/MotorArtillery.java','campaign/soldier/MotorArtilleryData.java',
 'campaign/soldier/MotorArtilleryMission.java','campaign/soldier/MotorArtilleryRound.java',
 'campaign/soldier/SoldierSquad.java','campaign/soldier/SiegeGroup.java',
 'ai/ground/ChunkLineLoaded.java','radionet/MiluStrikeOps.java','radionet/MiluStrikeCannon.java',
 'radionet/MiluStrikeJob.java','radionet/MiluStrikeAmmo.java','radionet/MiluStrikeCatalog.java',
]
RADIO=['radionet/MiluStrikeOps.java','radionet/MiluStrikeCannon.java',
       'radionet/MiluStrikeJob.java','radionet/MiluStrikeAmmo.java','radionet/MiluStrikeCatalog.java',
       'campaign/soldier/SoldierSquad.java']

def run(command,log):
    result=subprocess.run([str(x) for x in command],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    log.write_text(result.stdout)
    return result

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--skip-baseline',action='store_true')
    parser.add_argument('--jdk',type=Path,default=Path(os.environ['JAVA_HOME']) if os.environ.get('JAVA_HOME') else None)
    parser.add_argument('--baseline',default='1965b4b4192b3254ad567de08502cccd930126e3')
    args=parser.parse_args()
    javac=args.jdk/'bin/javac' if args.jdk else shutil.which('javac')
    java=args.jdk/'bin/java' if args.jdk else shutil.which('java')
    if not javac or not java: raise SystemExit('JDK 17 required: set JAVA_HOME or pass --jdk PATH')
    build=HERE/'tests/build'
    if build.exists(): shutil.rmtree(build)
    build.mkdir(parents=True)
    evidence=HERE/'tests/evidence';evidence.mkdir(exist_ok=True)
    spec=importlib.util.spec_from_file_location('motor_test_facades',HERE/'tests/facades.py')
    facades=importlib.util.module_from_spec(spec);spec.loader.exec_module(facades)
    stubs=facades.write(build/'facades')
    prod=[];before={}
    for relative in SOURCES:
        src=BASE/relative
        raw=src.read_bytes();before[str(src.relative_to(ROOT))]=hashlib.sha256(raw).hexdigest()
        target=build/'production'/relative;target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(raw);prod.append(target)
    classes=build/'classes';classes.mkdir()
    tests=[HERE/'tests/MotorBehaviorChecks.java',HERE/'tests/CannonRejectedCheck.java']
    compile_result=run([javac,'--release','17','-encoding','UTF-8','-d',classes,*prod,*stubs,*tests],evidence/'behavior-javac.log')
    if compile_result.returncode:
        print(compile_result.stdout);return 1
    current=run([java,'-cp',classes,'com.yourname.radaraddon.campaign.soldier.MotorBehaviorChecks'],evidence/'behavior.log')
    print(current.stdout,end='')
    rejected=run([java,'-cp',classes,'CannonRejectedCheck'],evidence/'rejected-current.log')
    print(rejected.stdout,end='')
    baseline=None
    baseline_blobs={}
    if not args.skip_baseline:
        old=[]
        for relative in RADIO:
            src=BASE/relative
            if relative in ('radionet/MiluStrikeOps.java','radionet/MiluStrikeCannon.java'):
                raw=subprocess.check_output(['git','show',f'{args.baseline}:{src.relative_to(ROOT)}'],cwd=ROOT)
                baseline_blobs[relative]=hashlib.sha1(('blob '+str(len(raw))+'\0').encode()+raw).hexdigest()
            else: raw=src.read_bytes()
            target=build/'old-production'/relative;target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(raw);old.append(target)
        old_classes=build/'old-classes';old_classes.mkdir()
        compiled_old=run([javac,'--release','17','-encoding','UTF-8','-d',old_classes,*old,*stubs,HERE/'tests/CannonRejectedCheck.java'],evidence/'baseline-javac.log')
        if compiled_old.returncode:
            print(compiled_old.stdout);return 1
        baseline=run([java,'-cp',old_classes,'CannonRejectedCheck'],evidence/'rejected-baseline.log')
        print('Unmodified baseline rejected insertion check exit:',baseline.returncode)
        print(baseline.stdout,end='')
    unchanged=all(hashlib.sha256((ROOT/p).read_bytes()).hexdigest()==sha for p,sha in before.items())
    record={'scope':'Actual 12 production sources; deterministic Minecraft/Forge/CBC and unrelated project boundary facades; not native runtime/API proof',
        'production':before,'productionUnchangedDuringRun':unchanged,'facadeFileCount':len(stubs),
        'currentCompileExit':compile_result.returncode,'behaviorExit':current.returncode,'rejectedCurrentExit':rejected.returncode,
        'baseline':args.baseline,'upstreamBaseline':'1965b4b4192b3254ad567de08502cccd930126e3','baselineProductionGitBlobs':baseline_blobs,'baselineExpectedFailureExit':None if baseline is None else baseline.returncode,
        'baselineFailureIsRejectedInsertion':baseline is not None and baseline.returncode!=0 and 'rejected addFreshEntity must report failure' in baseline.stdout,
        'facadeDefinitionsSha256':hashlib.sha256((HERE/'tests/facades.py').read_bytes()).hexdigest(),
        'jdk':str(args.jdk or javac),'nativeGame':'NOT_RUN','fullForgeGradleBuild':'NOT_RUN'}
    (evidence/'behavior-result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    good=current.returncode==0 and rejected.returncode==0 and unchanged
    if baseline is not None: good=good and record['baselineFailureIsRejectedInsertion']
    return 0 if good else 1

if __name__=='__main__':sys.exit(main())
