#!/usr/bin/env python3
"""Independent body lifecycle checks: full production classes, real MC block states, declared TAOV/VS boundaries."""
from pathlib import Path
import argparse,hashlib,importlib.util,json,os,shutil,subprocess
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
FILES=['ai/ground/body/GroundBlueprint.java','ai/ground/body/GroundTankBuild.java','ai/ground/body/GroundTankSpawner.java','ai/ground/GroundShipReset.java']
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def main():
    ap=argparse.ArgumentParser();ap.add_argument('--reference-command',type=Path,required=True)
    ap.add_argument('--baseline',default='4533d06');a=ap.parse_args()
    prior=json.loads(a.reference_command.read_text());javac=Path(prior[0]);java=javac.with_name('java')
    cp=os.pathsep.join(p for p in prior[prior.index('-cp')+1].split(os.pathsep) if Path(p).is_file() and 'signatures' not in p and 'interface-only' not in p)
    build=HERE/'build/body';evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    if build.exists():shutil.rmtree(build)
    for d in ['classes','empty','boundaries','oldclasses','old']:(build/d).mkdir(parents=True)
    spec=importlib.util.spec_from_file_location('body_boundaries',HERE/'body_boundaries.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
    boundaries=m.write(build/'boundaries');sources=[BASE/p for p in FILES]
    before={str(p.relative_to(ROOT)):digest(p) for p in sources}
    def run(cmd,name):
        result=subprocess.run(list(map(str,cmd)),cwd=ROOT,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (evidence/name).write_text(result.stdout);return result
    cmd=[javac,'--release','17','-proc:none','-implicit:none','-sourcepath',build/'empty','-cp',cp,'-d',build/'classes',*sources,*boundaries,HERE/'GroundBodyChecks.java']
    compiled=run(cmd,'body-javac.log')
    if compiled.returncode:raise SystemExit(compiled.stdout)
    resources=str(ROOT/'src/main/resources')+os.pathsep
    current=run([java,'-cp',str(build/'classes')+os.pathsep+resources+cp,'com.yourname.radaraddon.ai.ground.body.GroundBodyChecks'],'body-current.log')
    print(current.stdout)
    if current.returncode:raise SystemExit(current.returncode)
    old=[];blobs={}
    expected={'GroundBlueprint.java':'b93586010d8d19a6e9ded11e001f0dc1edf0f265',
              'GroundTankBuild.java':'644efb211041834a4a7dc8607a52e4241c119eba',
              'GroundTankSpawner.java':'7829a38d9d74eafc845fc48c2f79d18135619282',
              'GroundShipReset.java':'3304d52ed3e6390dbd2ee1b5a85b5d4a0149a639'}
    for p in sources:
        raw=subprocess.check_output(['git','show',a.baseline+':'+str(p.relative_to(ROOT))],cwd=ROOT)
        h=hashlib.sha1(b'blob '+str(len(raw)).encode()+b'\0'+raw).hexdigest()
        if h!=expected[p.name]:raise SystemExit('Wrong baseline '+p.name)
        blobs[p.name]=h;q=build/'old'/p.name;q.write_bytes(raw);old.append(q)
    oldcompile=run([javac,'--release','17','-proc:none','-implicit:none','-sourcepath',build/'empty','-cp',str(build/'classes')+os.pathsep+cp,'-d',build/'oldclasses',*old],'body-baseline-javac.log')
    if oldcompile.returncode:raise SystemExit(oldcompile.stdout)
    failures={}
    for mode,want in [('heading','armed imported guard must retain WEST'),('template','absent TAOV template must not fall back'),('graft','reference T72 turret graft'),('callback','failed guard assembly must notify combat'),('pool','pool reset must forget guard')]:
        r=run([java,'-cp',str(build/'oldclasses')+os.pathsep+str(build/'classes')+os.pathsep+resources+cp,'com.yourname.radaraddon.ai.ground.body.GroundBodyChecks',mode],'body-baseline-'+mode+'.log')
        failures[mode]={'exit':r.returncode,'expected':r.returncode!=0 and want in r.stdout};print(mode,failures[mode])
    report={'currentExit':current.returncode,'baseline':a.baseline,'oldGitBlobs':blobs,'oldCounterexamples':failures,'sourceSha256':before,
            'sourceUnchanged':all(digest(ROOT/p)==h for p,h in before.items()),'boundary':'Four complete production classes. MC BlockState, Direction, positions and bootstrapped vanilla registry are real; uninitialized ServerLevel is identity only, no world methods are executed. TAOV/VS and sibling callbacks are explicit observations, not simulated engine compatibility.'}
    (evidence/'body-result.json').write_text(json.dumps(report,indent=2)+'\n')
    (evidence/'body-command.json').write_text(json.dumps(list(map(str,cmd)),indent=2)+'\n')
    if not report['sourceUnchanged'] or not all(v['expected'] for v in failures.values()):raise SystemExit(1)
if __name__=='__main__':main()
