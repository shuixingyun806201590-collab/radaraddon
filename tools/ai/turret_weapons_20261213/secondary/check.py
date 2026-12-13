#!/usr/bin/env python3
"""Exact source behavior checks. Engine facades are explicit; no claim of a game or full Forge build."""
import argparse,hashlib,json,os,pathlib,shutil,subprocess,tempfile
HERE=pathlib.Path(__file__).resolve().parent
ROOT=HERE.parents[3]
SRC=ROOT/'src/main/java'
parser=argparse.ArgumentParser()
parser.add_argument('--jdk',type=pathlib.Path,default=pathlib.Path(os.environ.get('TURRET_JAVA_HOME','/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2')))
parser.add_argument('--baseline',default='863789e6b86a354ce432184222c224ae12f94d29')
args=parser.parse_args()
JDK=args.jdk
OUT=HERE/'evidence';OUT.mkdir(exist_ok=True)
WORK=pathlib.Path(tempfile.mkdtemp(prefix='turret-secondary-'))
report={'boundary':'Exact complete production Java classes with explicit engine/project boundary facades; not native game or Gradle validation','scopes':[]}
def run_scope(name,paths,harness,facades=None,old=None,expect_failure=None):
    work=WORK/name;code=work/'src';classes=work/'classes';code.mkdir(parents=True);classes.mkdir()
    hashes={}
    for p in paths:
        data=(SRC/p).read_bytes()
        if old and p==old[0]:
            data=subprocess.check_output(['git','show',old[1]+':src/main/java/'+p],cwd=ROOT)
            assert hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()=='4dfeb90edf258204a09aa7856d37bfc80285363b','Baseline must equal directly retrieved 863789e6 source blob'
        dest=code/p;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(data)
        hashes[p]=hashlib.sha256(data).hexdigest()
    for p,source in (facades or {}).items():
        dest=code/p;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(source)
    shutil.copy2(HERE/(harness+'.java'),code/(harness+'.java'))
    command=[str(JDK/'bin/javac'),'--release','17','-encoding','UTF-8','-d',str(classes)]+[str(p) for p in sorted(code.rglob('*.java'))]
    c=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (OUT/(name+'-javac.log')).write_text(c.stdout)
    if c.returncode: raise RuntimeError(name+' javac failed: '+c.stdout[-12000:])
    java=[str(JDK/'bin/java'),'-ea','-cp',str(classes),'com.yourname.radaraddon.ai.ground.secondary.'+harness]
    r=subprocess.run(java,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (OUT/(name+'.log')).write_text(r.stdout)
    if expect_failure:
        assert r.returncode!=0 and expect_failure in r.stdout,(name,r.stdout)
    else: assert r.returncode==0,(name,r.stdout)
    unchanged=all(hashlib.sha256((SRC/p).read_bytes()).hexdigest()==h for p,h in hashes.items() if not old or p!=old[0])
    assert unchanged,'Production sources changed while validating '+name
    report['scopes'].append({'source_unchanged':unchanged,'name':name,'source_sha256':hashes,'facade_paths':sorted(facades or {}),'javac_exit':c.returncode,'behavior_exit':r.returncode,'expected_regression':expect_failure,'output':r.stdout.strip()})
    print(name+': '+r.stdout.strip())
math=[
 'com/yourname/radaraddon/ai/ground/secondary/GroundSecondaryBallistics.java',
 'com/yourname/radaraddon/ai/ground/secondary/GroundSecondarySolution.java',
 'com/yourname/radaraddon/ai/ground/secondary/GroundSecondaryRules.java',
 'com/yourname/radaraddon/ai/ground/tac/GroundTrack.java',
 'com/yourname/radaraddon/ai/ground/tac/GroundTacRules.java',
 'com/yourname/radaraddon/rcws/GunPodBallistics.java',
 'com/yourname/radaraddon/rcws/RcwsBallistics.java']
run_scope('math',math,'SecondaryMathChecks')
from entry_facades import FACADES as entry
paths=['com/yourname/radaraddon/ai/ground/GroundTacUnit.java']
run_scope('entry-current',paths,'SecondaryEntryChecks',entry)
run_scope('entry-baseline',paths,'SecondaryEntryChecks',entry,old=(paths[0],args.baseline),expect_failure='tank tick must reach secondary weapon controller')
from behavior_facades import FACADES as behavior
paths=['com/yourname/radaraddon/ai/ground/secondary/'+name+'.java' for name in ['GroundSecondaryBallistics','GroundSecondarySolution','GroundSecondaryRules','GroundSecondaryRef','GroundSecondaryMounts','GroundSecondaryLine','GroundSecondaryGuns','GroundSecondaryWeapons','GroundSecondaryReload']]
paths+=math[3:]+['com/yourname/radaraddon/ai/ground/ChunkLineLoaded.java','com/yourname/radaraddon/bread/block/BreadHmgRules.java']
run_scope('behavior',paths,'SecondaryBehaviorChecks',behavior)
report['baseline_used']=args.baseline
report['immutable_integration_baseline']='863789e6b86a354ce432184222c224ae12f94d29'
(OUT/'result.json').write_text(json.dumps(report,indent=2,ensure_ascii=False)+'\n')
shutil.rmtree(WORK)
