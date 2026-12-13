#!/usr/bin/env python3
"""Independent rerun of frozen, source-hash-verified production behavior binaries.

Compiles the infantry policy anew with the original public runner. Other suites'
own recorded compile hashes must exactly match current source before execution.
"""
from pathlib import Path
import hashlib,json,os,subprocess

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
JAVA=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin/java')

def read(p):return json.loads((ROOT/p).read_text())
def verify(p,field):
    data=read(p);verified=[]
    for path,expected in data[field].items():
        file=Path(path)
        if not file.is_absolute():file=ROOT/(path if path.startswith('src/') else 'src/main/java/'+path)
        assert hashlib.sha256(file.read_bytes()).hexdigest()==expected,(p,path,'source differs from compiled evidence')
        verified.append(str(file.relative_to(ROOT)))
    return verified
def java_cmd(command_file,main,*args):
    old=read(command_file);cp=old[old.index('-d')+1]+os.pathsep+old[old.index('-cp')+1]
    return [str(JAVA),'-ea','-cp',cp,main,*args]

verified={
    'aux':verify('tools/ai/guards_combat_20261213/evidence/aux-result.json','sources'),
    'core':verify('tools/ai/guards_combat_20261213/evidence/controller-result.json','production_sources'),
    'aps':verify('tools/ai/nz90m_20261213/aps/evidence/result.json','sourceSha256'),
    'cannon':verify('tools/ai/guards_combat_20261213/cannon/evidence/result.json','sourceSha256'),
    'api':verify('tools/ai/guards_combat_20261213/evidence/api-result.json','source_sha256'),
}
checks=[
    ('core',[str(JAVA),'-ea','-cp','tools/ai/guards_combat_20261213/build/controller/classes','com.yourname.radaraddon.ai.ground.core.GuardControllerChecks'],None),
    ('secondary-regression',[str(JAVA),'-ea','-cp','tools/ai/guards_combat_20261213/build/aux/classes','com.yourname.radaraddon.ai.ground.secondary.SecondaryBehaviorChecks'],None),
    ('guard-aux',[str(JAVA),'-ea','-cp','tools/ai/guards_combat_20261213/build/aux/classes','com.yourname.radaraddon.ai.ground.secondary.GuardAuxChecks'],None),
    ('aps-native',[str(JAVA),'-ea','-cp','tools/ai/nz90m_20261213/aps/build/classes','com.yourname.radaraddon.bread.hardkill.SealedApsChecks'],None),
    ('aps-original-negative',[str(JAVA),'-ea','-cp','tools/ai/nz90m_20261213/aps/build/baseline-classes'+os.pathsep+'tools/ai/nz90m_20261213/aps/build/classes','com.yourname.radaraddon.bread.hardkill.SealedApsChecks','limit'],'fifth incoming round must survive'),
    ('cannon',java_cmd('tools/ai/guards_combat_20261213/cannon/evidence/command.json','com.yourname.radaraddon.ai.ground.guards.GuardCannonChecks'),None),
    ('target-iff',['python','tools/ai/ifv8_infantry_20261213/run.py','--output',str(HERE/'independent-iff-result.json')],None),
]
results=[]
for name,command,expected_failure in checks:
    r=subprocess.run(command,cwd=ROOT,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    passed=r.returncode==0 if expected_failure is None else r.returncode!=0 and expected_failure in r.stdout
    results.append({'name':name,'command':command,'exit':r.returncode,'expectedFailure':expected_failure,'passed':passed,'output':r.stdout})
    print(name, 'PASS' if passed else 'FAIL', r.stdout.strip().splitlines()[-1] if r.stdout.strip() else '')
report={'sourceVerifiedSuites':verified,'apiExit':read('tools/ai/guards_combat_20261213/evidence/api-result.json')['exit'],
        'runs':results,'allPassed':all(r['passed'] for r in results),
        'scope':'Independent rerun after source-hash verification. The explicit engine/mod boundaries of each original suite remain; this is not a native game or complete ForgeGradle build.'}
(HERE/'independent-reruns.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
assert report['allPassed']
