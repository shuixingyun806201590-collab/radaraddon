#!/usr/bin/env python3
"""Actual UR77 files and six verbatim server methods; deterministic engine boundaries, not native game."""
from pathlib import Path
import argparse,hashlib,importlib.util,json,re,shutil,subprocess
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
spec=importlib.util.spec_from_file_location('hmg_runner',HERE.parent/'hmg/run_behavior.py');hmg=importlib.util.module_from_spec(spec);spec.loader.exec_module(hmg)
PRODUCTION=hmg.PRODUCTION+['linecharge/'+n+'.java' for n in ['LineChargeLauncherBlock','LineChargeLauncherBlockEntity','LineChargeContraptionDevice','LineChargeLaunchPose','LineChargeLine','LineChargeLineNbt','LineChargeGeometry','LineChargeBudget','LineChargeRun','LineChargeTarget','LineChargeWorld','LineChargeSavedData','LineChargePart']]+['ai/ground/secondary/'+n+'.java' for n in ['GroundSecondaryReload','GroundUr77Guns','GroundUr77Corridor']]
SERVER='linecharge/LineChargeServer.java'
METHODS=['exitOf','launchPose','finite','fire','tether','launcherRemoved']
def sha(text):return hashlib.sha256(text.encode()).hexdigest()
def run(cmd):
 p=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);return p.returncode,p.stdout
def method(text,name):
 pat=r'^    @Override public [^\n]+\b' if name=='onRemove' else r'^    (?:(?:public|private|protected) )?static [^\n]+\b'
 start=re.search(pat+name+r'\(',text,re.M)
 if not start:raise ValueError('Missing actual method '+name)
 brace=text.index('{',start.start());depth=1;i=brace+1
 while depth:
  if text[i]=='{':depth+=1
  if text[i]=='}':depth-=1
  i+=1
 return text[start.start():i]
def server_source(source):
 imports='\n'.join(re.findall(r'^import (?:com.yourname.radaraddon.(?:RadarAddonMod|contraption.weapon.ContraptionWeapons|vs2.[^;]+)|java.util.UUID|net.minecraft.(?:core.[^;]+|server.level.ServerLevel|world.phys.Vec3));$',source,re.M))
 return 'package com.yourname.radaraddon.linecharge;\n'+imports+'\npublic final class LineChargeServer {\n    public static final double EXIT_Y=1.33;\n'+'\n'.join(method(source,n) for n in METHODS)+'\n}\n'
def build(javac,label,sources):
 home=HERE/'build'/label
 if home.exists():shutil.rmtree(home)
 src=home/'src';classes=home/'classes';classes.mkdir(parents=True)
 sp=importlib.util.spec_from_file_location('ur77_facades',HERE/'facades.py');facades=importlib.util.module_from_spec(sp);sp.loader.exec_module(facades)
 files=facades.write(src)
 for name in PRODUCTION+[SERVER]:
  out=src/'com/yourname/radaraddon'/name;out.parent.mkdir(parents=True,exist_ok=True)
  out.write_text(server_source(sources[name]) if name==SERVER else sources[name]);files.append(out)
 out=src/'com/yourname/radaraddon/linecharge/Ur77AdapterTest.java';shutil.copyfile(HERE/'Ur77AdapterTest.java',out);files.append(out)
 code,log=run([str(javac),'--release','17','-encoding','UTF-8','-proc:none','-d',str(classes)]+[str(p) for p in files]);return classes,code,log
def main():
 ap=argparse.ArgumentParser();ap.add_argument('--jdk',type=Path,required=True);ap.add_argument('--baseline-manifest',type=Path,required=True);a=ap.parse_args()
 sources={p:(BASE/p).read_text() for p in PRODUCTION+[SERVER]};before={p:sha(s) for p,s in sources.items()}
 evidence=HERE/'evidence';evidence.mkdir(exist_ok=True);javac=a.jdk/'bin/javac';java=a.jdk/'bin/java'
 classes,code,log=build(javac,'current',sources);(evidence/'compile-current.log').write_text(log)
 if code:print(log);raise SystemExit(code)
 code,log=run([str(java),'-cp',str(classes),'com.yourname.radaraddon.linecharge.Ur77AdapterTest']);(evidence/'behavior-current.log').write_text(log);print(log,end='')
 if code:raise SystemExit(code)
 baseline={r['path'].removeprefix('src/main/java/com/yourname/radaraddon/'):r for r in json.loads(a.baseline_manifest.read_text())}
 cases=[('nbt','linecharge/LineChargeLineNbt.java',None,'moving','NBT roundtrip preserves captured UUID/local'),('frame',SERVER,'fire','moving','native line starts at captured world exit'),('assembly','linecharge/LineChargeLauncherBlock.java','onRemove','assembly','Create moving removal must not orphan original line'),('fault','linecharge/LineChargeLauncherBlock.java','fire','fault','accepted native task retains success when optional feedback throws')]
 results=[]
 for label,path,name,select,expected in cases:
  old=baseline[path];changed=dict(sources)
  changed[path]=old['content'] if name is None else sources[path].replace(method(sources[path],name),method(old['content'],name))
  classes,cc,cl=build(javac,'baseline-'+label,changed);(evidence/('compile-baseline-'+label+'.log')).write_text(cl)
  if cc:print(cl);raise SystemExit('Old source must compile to count as a behavioral counterexample')
  tc,tl=run([str(java),'-cp',str(classes),'com.yourname.radaraddon.linecharge.Ur77AdapterTest',select]);(evidence/('behavior-baseline-'+label+'.log')).write_text(tl)
  valid=tc!=0 and expected in tl
  results.append({'label':label,'sourcePath':path,'immutableBaseline':old['baseline'],'oldGitBlobSha':old['sha'],'oldWholeSourceSha256':sha(old['content']),'exactOldMethod':name,'oldUsedSourceSha256':sha(old['content'] if name is None else method(old['content'],name)),'compileExitCode':cc,'testExitCode':tc,'expectedAssertion':expected,'behavioralCounterexample':valid})
  print(('PASS' if valid else 'FAIL')+' old-source counterexample '+label)
  if not valid:print(tl);raise SystemExit('Expected assertion did not fail')
 stable=all(sha((BASE/p).read_text())==h for p,h in before.items())
 result={'status':'PASS' if stable else 'SOURCE_CHANGED_DURING_EXECUTION','completeProductionFileCount':len(PRODUCTION),'productionSources':{'src/main/java/com/yourname/radaraddon/'+p:h for p,h in before.items()},'exactServerMethods':{n:sha(method(sources[SERVER],n)) for n in METHODS},'sourceUnchangedDuringExecution':stable,'currentExitCode':code,'counterexamples':results,'harnessSha256':sha((HERE/'Ur77AdapterTest.java').read_text()),'facadesSha256':sha((HERE/'facades.py').read_text()),'inheritedFacadesSha256':sha((HERE.parent/'hmg/facades.py').read_text()),'jdk':str(a.jdk),'notValidated':['Native Minecraft/Forge game lifecycle or renderer','Actual Create/TAOV shared bridge implementation','Real Minecraft world destruction/terrain/VS engine adapters','Native server event/network shell or persistent save-directory I/O']}
 (evidence/'behavior-result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n');raise SystemExit(0 if stable else 1)
if __name__=='__main__':main()
