#!/usr/bin/env python3
"""Execute unchanged complete HMG production files against declared engine/bridge/CBC boundaries.

The exact real files are copied byte-for-byte, not reimplemented in a test harness. This is
not a native game, ForgeGradle packaging, real CBC spawn, or Create lifecycle test.
"""
from pathlib import Path
import argparse,hashlib,importlib.util,json,os,shutil,subprocess
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
PRODUCTION=[
'bread/block/BreadHmgGun.java','bread/block/BreadHmgRules.java','bread/block/BreadHmgAim.java',
'bread/block/BreadHmgAccess.java','bread/block/BreadHmgAmmo.java','bread/block/BreadHmgFire.java',
'bread/block/BreadHmgControl.java','bread/block/BreadHmgContraptionDevice.java',
'bread/block/entity/HeavymachinegunBlockEntity.java','bread/block/entity/Heavymachinegun2BlockEntity.java',
'bread/block/entity/Heavymachinegun3BlockEntity.java','bread/entity/BreadHmgSeatEntity.java',
'bread/world/inventory/HeavymachinegunguiMenu.java','contraption/weapon/WeaponAddress.java',
'contraption/weapon/WeaponDevice.java','rcws/MgRcwsBlock.java','rcws/RcwsContraptionDevice.java','rcws/RcwsBallistics.java','rcws/RcwsMountPose.java','rcws/RcwsContraptionFrame.java']

def digest(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def run(command):
    p=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    return p.returncode,p.stdout

def build(javac,label,substitution=None):
    home=HERE/'build'/label
    if home.exists():shutil.rmtree(home)
    source=home/'src';classes=home/'classes';classes.mkdir(parents=True)
    spec=importlib.util.spec_from_file_location('hmg_facades',HERE/'facades.py');facades=importlib.util.module_from_spec(spec);spec.loader.exec_module(facades)
    generated=facades.write(source)
    actual=[]
    for name in PRODUCTION:
        src=substitution[1] if substitution and substitution[0]==name else BASE/name
        out=source/'com/yourname/radaraddon'/name;out.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(src,out);actual.append(out)
    harness=source/'tests/HmgBehaviorTest.java';harness.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(HERE/'HmgBehaviorTest.java',harness)
    code,log=run([str(javac),'--release','17','-proc:none','-encoding','UTF-8','-d',str(classes)]+[str(x) for x in generated+actual+[harness]])
    return classes,code,log

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--jdk',type=Path,required=True)
    parser.add_argument('--baseline-root',type=Path,required=True)
    args=parser.parse_args();javac=args.jdk/'bin/javac';java=args.jdk/'bin/java'
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    before={p:digest(BASE/p) for p in PRODUCTION}
    classes,code,log=build(javac,'current');(evidence/'compile-current.log').write_text(log)
    if code:print(log);raise SystemExit(code)
    code,log=run([str(java),'-cp',str(classes),'tests.HmgBehaviorTest']);(evidence/'behavior-current.log').write_text(log);print(log,end='')
    if code:raise SystemExit(code)
    counterexamples=[]
    for filename,case,expected in [('bread/block/BreadHmgFire.java','fire','same-tick duplicate is denied'),('bread/block/BreadHmgAim.java','frame','captured model kind'),('bread/block/entity/HeavymachinegunBlockEntity.java','save','save/load preserves in-progress reload timer')]:
        old=args.baseline_root/filename
        classes,compile_code,compile_log=build(javac,'baseline-'+case,(filename,old));(evidence/('compile-baseline-'+case+'.log')).write_text(compile_log)
        if compile_code:print(compile_log);raise SystemExit('Old source must compile before it is a behavioral counterexample')
        failed,output=run([str(java),'-cp',str(classes),'tests.HmgBehaviorTest',case]);(evidence/('behavior-baseline-'+case+'.log')).write_text(output)
        valid=failed!=0 and expected in output
        counterexamples.append({'replacedProductionPath':filename,'immutableBaseline':'863789e6b86a354ce432184222c224ae12f94d29','oldSourceSha256':digest(old),'oldGitBlobSha':hashlib.sha1(('blob '+str(old.stat().st_size)+'\0').encode()+old.read_bytes()).hexdigest(),'compileExitCode':compile_code,'testExitCode':failed,'expectedAssertion':expected,'behavioralCounterexample':valid})
        print(('PASS' if valid else 'FAIL')+' old-source counterexample '+case)
        if not valid:print(output);raise SystemExit('Old code did not fail the expected assertion')
    # Independent review found a stale-seat cleanup race in the first delivered candidate.
    # Keep that exact whole production file as a reproducible behavioral control as well.
    seat_record=json.loads((HERE/'seat-review-baseline.json').read_text())
    seat_bytes=seat_record['content'].encode('utf-8')
    seat_blob=hashlib.sha1(('blob '+str(len(seat_bytes))+'\0').encode()+seat_bytes).hexdigest()
    if seat_blob!=seat_record['sha'] or seat_record['baseline']!='9cbde1855dd2cdbb6f7dd955442f375d5f6edfae':
        raise SystemExit('Seat review control does not match the exact delivered candidate')
    old_seat=HERE/'build/review-control/BreadHmgSeatEntity.java';old_seat.parent.mkdir(parents=True,exist_ok=True);old_seat.write_bytes(seat_bytes)
    filename='bread/entity/BreadHmgSeatEntity.java';case='seat-race';expected="old empty seat cannot clear a newly mounted seat's operator"
    classes,compile_code,compile_log=build(javac,'baseline-'+case,(filename,old_seat));(evidence/('compile-baseline-'+case+'.log')).write_text(compile_log)
    if compile_code:print(compile_log);raise SystemExit('Old seat source must compile before it is a behavioral counterexample')
    failed,output=run([str(java),'-cp',str(classes),'tests.HmgBehaviorTest',case]);(evidence/('behavior-baseline-'+case+'.log')).write_text(output)
    valid=failed!=0 and expected in output
    counterexamples.append({'replacedProductionPath':filename,'immutableBaseline':seat_record['baseline'],'oldSourceSha256':digest(old_seat),'oldGitBlobSha':seat_blob,'compileExitCode':compile_code,'testExitCode':failed,'expectedAssertion':expected,'behavioralCounterexample':valid})
    print(('PASS' if valid else 'FAIL')+' delivered-source counterexample '+case)
    if not valid:print(output);raise SystemExit('Delivered seat source did not fail the expected assertion')
    unchanged=all(digest(BASE/p)==h for p,h in before.items())
    result={'status':'PASS' if unchanged else 'SOURCE_CHANGED_DURING_TEST','productionSources':{'src/main/java/com/yourname/radaraddon/'+p:h for p,h in before.items()},'completeProductionFileCount':len(PRODUCTION),'currentTestExitCode':code,'unchangedDuringExecution':unchanged,'counterexamples':counterexamples,'jdk':str(args.jdk),'engineBoundary':'Deterministic engine, shared bridge, registered block markers, and CBC acceptance facades; no engine or Create runtime behavior claimed','facadesSha256':digest(HERE/'facades.py'),'harnessSha256':digest(HERE/'HmgBehaviorTest.java'),'notValidated':['Real Minecraft/Forge runtime','Create and TAOV capture/flush/disassembly implementation','Real CBC projectile constructor and addFreshEntity integration','Native UI/OpenGL/game rendering','Network transport timing','Native multiplayer or save-directory I/O']}
    (evidence/'behavior-result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    raise SystemExit(0 if unchanged else 1)
if __name__=='__main__':main()
