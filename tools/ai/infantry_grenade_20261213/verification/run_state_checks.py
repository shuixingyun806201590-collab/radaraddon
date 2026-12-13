#!/usr/bin/env python3
from pathlib import Path
import hashlib,json,subprocess
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[3]
JDK=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin')
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def main():
    names=['SoldierGrenadeState','SoldierGrenadeGate','SoldierGrenadePose','SoldierBlend','SoldierPose']
    sources=[ROOT/'src/main/java/com/yourname/radaraddon/campaign/soldier'/(n+'.java') for n in names]
    build=HERE/'build-state';build.mkdir(exist_ok=True)
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    before={str(p.relative_to(ROOT)):sha(p) for p in sources}
    cmd=[str(JDK/'javac'),'--release','17','-encoding','UTF-8','-d',str(build)]+list(map(str,sources))+[str(HERE/'GrenadeStateChecks.java')]
    c=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    if c.returncode:raise SystemExit(c.stdout)
    run=subprocess.run([str(JDK/'java'),'-cp',str(build),'com.yourname.radaraddon.campaign.soldier.GrenadeStateChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'state.log').write_text(run.stdout)
    record={'scope':'Actual production finite inventory/action and squad reservation classes; explicit cancellation, duplicate callback, timeout, save/restore boundary scenarios','exitCode':run.returncode,'sources':before,'sourceUnchanged':all(sha(ROOT/p)==h for p,h in before.items()),'output':run.stdout,'notValidated':['Minecraft entity/NBT adapter integration','live AI selection or friend safety']}
    (evidence/'state-result.json').write_text(json.dumps(record,indent=2)+'\n');print(run.stdout,end='');return run.returncode
if __name__=='__main__':raise SystemExit(main())
