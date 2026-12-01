"""Real-game visual/state check; intentionally separate from clean performance probe."""
from pathlib import Path
import os,sys,subprocess,zipfile,hashlib,json
p=Path(__file__).resolve().parent;b=p.parent
sys.path.insert(0,str(b))
from run_isolated_flight import PACK,FORGE
lib=PACK.parents[1]/'libraries';forge=lib/f'net/minecraftforge/forge/{FORGE}'
profile=json.loads((PACK/(PACK.name+'.json')).read_text(encoding='utf-8-sig'))
base=p/'cloud-probe.jar'
cp=[base,forge/f'forge-{FORGE}-client.jar',lib/'net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar']
cp += [lib/i['downloads']['artifact']['path'] for i in profile['libraries'] if i.get('downloads',{}).get('artifact',{}).get('path') and (lib/i['downloads']['artifact']['path']).is_file()]
cp += [forge/f'forge-{FORGE}-universal.jar',*[lib/f'net/minecraftforge/{kind}/{FORGE}/{kind}-{FORGE}.jar' for kind in ('fmlcore','javafmllanguage')]]
classes=p/'diagnostics/visual-state-classes';classes.mkdir(exist_ok=True)
sources=[p/'diagnostics'/name for name in ('CloudCpuCost.java','MixinCloudCpuCost.java','MixinCloudCpuRender.java','MixinChunkCpuCost.java','MixinFarUploadCpuCost.java','MixinClientTickCost.java','MixinPresentCost.java','MixinChunkPacketCost.java','MixinGameRenderCost.java','MixinMainTasksCost.java')]
subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),*map(str,sources)],check=True)
probe=p/'diagnostics/visual-state-probe.jar'
with zipfile.ZipFile(base) as old,zipfile.ZipFile(probe,'w',compression=zipfile.ZIP_DEFLATED) as out:
 for item in old.infolist():
  raw=old.read(item.filename)
  if item.filename=='transition.mixins.json':
   mixins=json.loads(raw);mixins.setdefault('client',[]).extend(['MixinCloudCpuCost','MixinCloudCpuRender','MixinChunkCpuCost','MixinFarUploadCpuCost','MixinClientTickCost','MixinPresentCost','MixinChunkPacketCost','MixinGameRenderCost','MixinMainTasksCost']);raw=json.dumps(mixins).encode()
  out.writestr(item,raw)
 for f in classes.rglob('*.class'):out.write(f,f.relative_to(classes).as_posix())
env=os.environ.copy()
for key in ('CLOUD_GC_FIXED','HAIHOU_TIMING_COMPANION','HAIHOU_TIMING_SHA'):env.pop(key,None)
env.update(PYTHONPATH=str(b/'transition-1130'),HAIHOU_TERRAIN='cold',HAIHOU_TIMING_PROBE=str(probe),LOW30_COLLECTOR='production',LOW30_CODE_CACHE='512',LOW30_JIT_PRIORITY='normal',LOW30_JIT_COUNT='default',PYTHONUTF8='1',CLOUD_DISABLED='false',CLOUD_PHOTOS='false',CLOUD_DIAGNOSTICS='full-frame-cpu-cost',CLOUD_GC_PROFILE='production',CLOUD_RUNTIME='production',CLOUD_GC_DETAIL='0',CLOUD_SAFEPOINT_TRACE='0')
print('CPU cost probe',hashlib.sha256(probe.read_bytes()).hexdigest(),flush=True)
sys.exit(subprocess.run([sys.executable,'-X','utf8',str(p/'run.py'),'--role','candidate','--mod',str(Path(sys.argv[1]).resolve()),'--manual-spark','--heap','10547'],env=env).returncode)
