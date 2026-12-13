#!/usr/bin/env python3
"""Run the immutable existing UR77 native Java state-machine harness, not its separate Python source-contract checks."""
from pathlib import Path
import argparse,ast,hashlib,json,shutil,subprocess
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
NAMES=['LineChargeGeometry','LineChargeLine','LineChargeBudget','LineChargeTarget','LineChargeWorld','LineChargeRun','LineChargeLineNbt']
def sha(b):return hashlib.sha256(b).hexdigest()
def run(cmd):
 p=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);return p.returncode,p.stdout

def main():
 p=argparse.ArgumentParser();p.add_argument('--jdk',type=Path,required=True);a=p.parse_args()
 ref=json.loads((HERE/'native-reference.json').read_text());source=ref['content'];tree=ast.parse(source)
 variables={}
 for n in tree.body:
  if isinstance(n,ast.Assign):
   for t in n.targets:
    if isinstance(t,ast.Name) and t.id in ['NBT_STUB','HARNESS']:variables[t.id]=ast.literal_eval(n.value)
 actual_blob=hashlib.sha1(('blob '+str(len(source.encode()))+'\0').encode()+source.encode()).hexdigest()
 if actual_blob!=ref['sha']:raise SystemExit('Immutable harness Git blob mismatch')
 home=HERE/'build/native'
 if home.exists():shutil.rmtree(home)
 classes=home/'classes';classes.mkdir(parents=True);src=home/'src';src.mkdir()
 inputs=[];hashes={}
 for n in NAMES:
  path=ROOT/'src/main/java/com/yourname/radaraddon/linecharge'/(n+'.java');out=src/(n+'.java');shutil.copyfile(path,out);inputs.append(out);hashes[str(path.relative_to(ROOT))]=sha(path.read_bytes())
 for name,var in [('CompoundTag','NBT_STUB'),('Ur77Harness','HARNESS')]:
  out=src/(name+'.java');out.write_text(variables[var]);inputs.append(out)
 evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
 cc,cl=run([str(a.jdk/'bin/javac'),'--release','17','-encoding','UTF-8','-proc:none','-d',str(classes)]+[str(x) for x in inputs]);(evidence/'native-compile.log').write_text(cl)
 if cc:print(cl);raise SystemExit(cc)
 code,log=run([str(a.jdk/'bin/java'),'-cp',str(classes),'Ur77Harness']);(evidence/'native-model.log').write_text(log);print(log,end='')
 stable=all(sha((ROOT/k).read_bytes())==v for k,v in hashes.items())
 (evidence/'native-result.json').write_text(json.dumps({'status':'PASS' if code==0 and stable else 'FAIL','exitCode':code,'sourceUnchangedDuringExecution':stable,'immutableHarnessPath':ref['path'],'immutableGitRef':ref['ref'],'immutableGitBlobSha':ref['sha'],'harnessSha256':sha(variables['HARNESS'].encode()),'nbtStubSha256':sha(variables['NBT_STUB'].encode()),'completeProductionSources':hashes,'scope':'Only the seven actual native Java production model files against the original immutable Java harness and NBT boundary. Not the original Python source-contract checks or native Minecraft runtime.'},ensure_ascii=False,indent=2)+'\n')
 raise SystemExit(0 if code==0 and stable else 1)
if __name__=='__main__':main()
