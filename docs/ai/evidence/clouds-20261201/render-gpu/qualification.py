"""Separate visual / GL state / GPU diagnostic pass, never scored as frame performance."""
from pathlib import Path
import os,sys,subprocess,zipfile,json,hashlib
P=Path(__file__).resolve().parent;B=P.parent;OLD=B/'cloud-1201'
context={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],context)
base=OLD/'cloud-probe.jar';cp=[base,*context['cp']]
classes=P/'visual-classes';classes.mkdir(exist_ok=True)
sources=[OLD/'diagnostics/CloudStateAssert.java',OLD/'diagnostics/MixinCloudStateAssert.java',P/'RenderWitness.java']
subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),*map(str,sources)],check=True)
probe=P/'visual-probe.jar'
with zipfile.ZipFile(base) as src,zipfile.ZipFile(probe,'w',compression=zipfile.ZIP_DEFLATED) as out:
    for item in src.infolist():
        raw=src.read(item.filename)
        if item.filename=='transition.mixins.json':
            c=json.loads(raw);c.setdefault('client',[]).append('MixinCloudStateAssert');raw=json.dumps(c).encode()
        out.writestr(item,raw)
    for item in classes.rglob('*.class'):out.write(item,item.relative_to(classes).as_posix())
env=os.environ.copy()
for k in list(env):
    if k.startswith(('CLOUD_','CHUNK_','HAIHOU_','LOW30_')):env.pop(k)
env.update(PYTHONPATH=str(B/'transition-1130'),HAIHOU_TERRAIN='cold',HAIHOU_TIMING_PROBE=str(probe),LOW30_COLLECTOR='production',LOW30_CODE_CACHE='512',LOW30_JIT_PRIORITY='normal',LOW30_JIT_COUNT='default',PYTHONUTF8='1',CLOUD_DISABLED='false',CLOUD_PHOTOS='true',CLOUD_DIAGNOSTICS='visual-gl-state-gpu',CLOUD_GC_PROFILE='production',JAVA_TOOL_OPTIONS='-Dradar.farmesh.gpuTiming=true')
print('Diagnostic probe',hashlib.sha256(probe.read_bytes()).hexdigest(),flush=True)
sys.exit(subprocess.run([sys.executable,'-X','utf8',str(OLD/'run.py'),'--role','candidate','--mod',str(P/'candidate-4cb20715b.jar'),'--manual-spark','--heap','10547'],env=env).returncode)
