"""Run after reobfJar. Arguments: compile classpath file, MixinExtras common jar, sealed mod jar, scratch directory."""
import subprocess,json,sys,tempfile
from pathlib import Path
tests=Path(__file__).resolve().parent
cpfile,extra,mod,base=[Path(arg).resolve(strict=True) for arg in sys.argv[1:]]
tmp=Path(tempfile.mkdtemp(dir=base,prefix='block-trace-'))
print(tmp,flush=True)
cp=cpfile.read_text().strip()
mc=next(Path('build/fg_cache/net/minecraftforge/forge').glob('*47.2.0/*srg.jar')).resolve()
svc=tmp/'META-INF/services'
svc.mkdir(parents=True)
for n in ['IMixinService','IGlobalPropertyService']:
 (svc/('org.spongepowered.asm.service.'+n)).write_text('ProbeService\n')
name='net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity'
s=(tests/'ProbeService.java').read_text()
s=s[:s.index('        for (String suffix')]+'        for(String name:List.of("'+name+'")) {\n'+s[s.index('            String path ='):]
(tmp/'ProbeService.java').write_text(s)
(tmp/'probe.mixins.json').write_text(json.dumps(dict(required=True,minVersion='0.8.5',package='com.yourname.radaraddon.mixin.vs',compatibilityLevel='JAVA_17',mixins=['MixinShipBlockTimer'])))
cp=str(tmp)+';'+str(extra)+';'+cp
dev=Path('build/classes/java/main').resolve()
src=Path('src/main/java/com/yourname/radaraddon').resolve()
subprocess.run(['javac','-encoding','UTF-8','-proc:none','-cp',cp+';'+str(dev),'-d',str(tmp),tmp/'ProbeService.java',tests/'ProfileCodecTest.java',src/'network/IslandProfilePacket.java',src/'vs2/IslandSourceTrace.java',src/'mixin/vs/MixinShipBlockTimer.java'],cwd=tmp,check=True)
subprocess.run(['java','-ea','-cp',cp+';'+str(dev),'ProfileCodecTest'],cwd=tmp,check=True)
for mode in ['mapped','srg']:
 target=tmp/mode
 classpath=cp+';'+str(dev)
 if mode=='srg':
  classpath=str(mc)+';'+classpath
  classpath=str(mod)+';'+classpath
 subprocess.run(['java','-ea','-cp',classpath,'ProbeService',target],cwd=tmp,check=True)
 code=subprocess.check_output(['javap','-p','-c','-classpath',str(target),name],cwd=tmp,text=True)
 calls=[line for line in code.splitlines() if 'invoke' in line and ('radar$' in line or 'BlockEntityTicker.' in line)]
 print(mode,'ticker hooks',len(calls))
 assert len(calls)==3 and 'radar$startBlock' in calls[0] and 'BlockEntityTicker.' in calls[1] and 'radar$finishBlock' in calls[2]
 print('PASS',mode,'timer brackets exactly one ticker')
