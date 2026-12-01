from pathlib import Path
import os,sys,subprocess,zipfile,json,hashlib
P=Path(__file__).resolve().parent;B=P.parent;OLD=B/'cloud-1201'
source=P/'visual-source';source.mkdir(exist_ok=True)
witness=(OLD/'src/hsebench/CloudWitness.java').read_text()
witness=witness.replace('1000,1800,2600,3100,3600,4200,4700,5200,5800,6500,7100,7800','13000,14000,14850,15100,15800,17200,18000,19800,21050,22000,23800,24900')
witness=witness.replace('if(++frames<5)return;', 'if(++frames<7)return;')
witness=witness.replace('x*2,y*2','x*(int)field("width")/w,y*(int)field("height")/h')
witness=witness.replace('+field("height")+', '+field("height")+",\\\"cloudWidth\\\":"+field("halfWidth")+",\\\"cloudHeight\\\":"+field("halfHeight")+')
(source/'CloudWitness.java').write_text(witness)
video=(OLD/'src/hsebench/CloudVideo.java').read_text().replace('static final int W=640,H=360','static final int W=1280,H=800').replace('burst==0?1600:4600','burst==0?14500:22000')
(source/'CloudVideo.java').write_text(video)
(source/'CloudVideoFrame.java').write_text((OLD/'src/hsebench/CloudVideoFrame.java').read_text())
context={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],context)
base=P/'render-probe.jar';cp=[base,*context['cp']]
classes=P/'visual-classes';classes.mkdir(exist_ok=True)
sources=[*source.glob('*.java'),OLD/'diagnostics/CloudStateAssert.java',OLD/'diagnostics/MixinCloudStateAssert.java']
subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),*map(str,sources)],check=True)
probe=P/'visual-probe.jar'
with zipfile.ZipFile(base) as src,zipfile.ZipFile(probe,'w',compression=zipfile.ZIP_DEFLATED) as out:
 for item in src.infolist():
  if (classes/item.filename).exists():continue
  raw=src.read(item.filename)
  if item.filename=='transition.mixins.json':
   cfg=json.loads(raw);cfg.setdefault('client',[]).append('MixinCloudStateAssert');raw=json.dumps(cfg).encode()
  out.writestr(item,raw)
 for f in classes.rglob('*.class'):out.write(f,f.relative_to(classes).as_posix())
env=os.environ.copy()
for k in list(env):
 if k.startswith(('CLOUD_','CHUNK_','HAIHOU_','LOW30_')):env.pop(k)
env.update(PYTHONPATH=str(B/'transition-1130'),HAIHOU_TERRAIN='cold',HAIHOU_TIMING_PROBE=str(probe),LOW30_COLLECTOR='production',LOW30_CODE_CACHE='512',LOW30_JIT_PRIORITY='normal',LOW30_JIT_COUNT='default',PYTHONUTF8='1',CLOUD_WIDTH='2560',CLOUD_HEIGHT='1600',CLOUD_DISABLED='false',CLOUD_PHOTOS='true',CLOUD_DIAGNOSTICS='visual-gl-state-gpu',CLOUD_GC_PROFILE='production',CHUNK_PHOTOS='false',CHUNK_SENTINEL='false',CHUNK_ADAPTIVE='true',JAVA_TOOL_OPTIONS='-Dradar.farmesh.gpuTiming=true')
print('Diagnostic probe',hashlib.sha256(probe.read_bytes()).hexdigest(),flush=True)
raise SystemExit(subprocess.run([sys.executable,'-X','utf8',str(P/'run.py'),'--role','candidate','--mod',json.loads((P/'candidate.json').read_text())['frozen'],'--manual-spark','--heap','10547'],env=env).returncode)
