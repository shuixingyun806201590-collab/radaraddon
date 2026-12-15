# Isolated DH probe. Takes read-only inputs and creates a fresh output directory.
import json, argparse, hashlib, os, subprocess, tempfile
from pathlib import Path

p=argparse.ArgumentParser()
p.add_argument('dh',type=Path)
p.add_argument('classpath',type=Path,help='Forge 1.20.1 compile classpath with ASM, LWJGL and natives')
p.add_argument('out',type=Path)
args=p.parse_args()
dh=args.dh.resolve(strict=True)
if hashlib.sha256(dh.read_bytes()).hexdigest()!='e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2':
    raise SystemExit('Unexpected DH build. Review bytecode before testing.')
root=Path(__file__).resolve().parent
args.out.mkdir(exist_ok=True,parents=True)
work=Path(tempfile.mkdtemp(prefix='dh-test-',dir=args.out.resolve()))
print(work,flush=True)
cp=os.pathsep.join([str(work),str(dh),args.classpath.read_text().strip()])
def run(command,cwd=work):
    r=subprocess.run(command,cwd=cwd,timeout=65)
    if r.returncode: raise SystemExit(r.returncode)
run(['javac','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(work),*map(str,root.glob('*.java')),
     *map(str,(root.parents[2]/'src/main/java/com/yourname/radaraddon/dhground/client').glob('DhGroundObjectAir*.java')),
     str(root.parents[2]/'src/main/java/com/yourname/radaraddon/dhground/DhGroundObjectChunk.java')])
java=root.parents[2]/'src/main/java/com/yourname/radaraddon'
services=work/'META-INF/services'
services.mkdir(parents=True)
for name in ['IMixinService','IGlobalPropertyService']:
    (services/('org.spongepowered.asm.service.'+name)).write_text('ProbeService\n')
host=(root.parent/'vs_idle/ProbeService.java').read_text()
host=host.replace('com.llamalad7.mixinextras.MixinExtrasBootstrap.init();','')
host=host[:host.index('for (String suffix')] + 'for (String suffix : List.of("LodRenderSection","LodQuadTree")) {\n' + host[host.index('String name = "org.valkyrienskies.'):]
(work/'ProbeService.java').write_text(host.replace('org.valkyrienskies.','com.seibel.distanthorizons.core.render.'))
mixins=['MixinDhAirColumns','MixinDhAirOrder']
(work/'probe.mixins.json').write_text(json.dumps(dict(required=True,minVersion='0.8.5',
    package='com.yourname.radaraddon.mixin.dh',compatibilityLevel='JAVA_17',mixins=mixins)))
woven=work/'woven'
run(['javac','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(work),'ProbeService.java',
    *[str(java/'mixin/dh'/(name+'.java')) for name in mixins]])
run(['java','-ea','-cp',cp,'ProbeService',str(woven)])
run(['java','-ea','-Dair.production=true','-XX:ActiveProcessorCount=4','-Xmx768m','-cp',str(woven)+os.pathsep+cp,'Probe'],woven)
assert (woven/'baseline.png').read_bytes()==(woven/'restored.png').read_bytes()
assert (woven/'partial.png').read_bytes()!=(woven/'temporary.png').read_bytes()
run(['java','-ea','-cp',cp,'Overlap',str(root.parents[2]/'src/main/resources/assets/radaraddon/shaders/core')])
for cls in ['Patch','Probe']:
    run(['java','-ea','-XX:ActiveProcessorCount=4','-Xmx768m','-cp',cp,cls])
assert (work/'baseline.png').read_bytes()==(work/'restored.png').read_bytes()
assert (work/'temporary.png').read_bytes()!=(work/'restored.png').read_bytes()
if hashlib.sha256(dh.read_bytes()).hexdigest()!='e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2':
    raise SystemExit('DH changed')
print('PASS pixel restoration, unchanged input jar')
