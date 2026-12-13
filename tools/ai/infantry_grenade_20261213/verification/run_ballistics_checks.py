#!/usr/bin/env python3
from pathlib import Path
import hashlib,json,subprocess
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
JDK=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin')
def main():
    source=ROOT/'src/main/java/com/yourname/radaraddon/campaign/soldier/SoldierGrenadeBallistics.java'
    build=HERE/'build-ballistics';build.mkdir(exist_ok=True)
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    before=hashlib.sha256(source.read_bytes()).hexdigest()
    compile_cmd=[str(JDK/'javac'),'--release','17','-encoding','UTF-8','-d',str(build),str(source),str(HERE/'GrenadeBallisticsChecks.java')]
    c=subprocess.run(compile_cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    if c.returncode:raise SystemExit(c.stdout)
    run_cmd=[str(JDK/'java'),'-cp',str(build),'com.yourname.radaraddon.campaign.soldier.GrenadeBallisticsChecks']
    run=subprocess.run(run_cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'ballistics.log').write_text(run.stdout)
    result={'scope':'Actual production pure Java ballistic solver compared against independent geometric-series native-tick reference','exitCode':run.returncode,'sourceSha256':before,'sourceUnchanged':before==hashlib.sha256(source.read_bytes()).hexdigest(),'output':run.stdout,'compileCommand':compile_cmd,'runCommand':run_cmd,'notValidated':['world collisions','VS transforms','Minecraft native entity integration']}
    (evidence/'ballistics-result.json').write_text(json.dumps(result,indent=2)+'\n')
    print(run.stdout,end='');return run.returncode
if __name__=='__main__':raise SystemExit(main())
