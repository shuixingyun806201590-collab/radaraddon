"""Build only the isolated AI FPS probe against the installed SRG API (no game rebuild)."""
from pathlib import Path
import argparse,json,subprocess,tempfile,zipfile,os
ROOT=Path(__file__).resolve().parents[3]
PACK=Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0')
LIB=PACK.parents[1]/'libraries'
VERSION='1.20.1-47.3.32'
BASE=PACK/'mods/early-warning-0.1.7.0.jar'
profile=json.loads((PACK/(PACK.name+'.json')).read_text(encoding='utf-8-sig'))
cp=[BASE,LIB/f'net/minecraftforge/forge/{VERSION}/forge-{VERSION}-client.jar',LIB/'net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar']
for item in profile['libraries']:
 p=item.get('downloads',{}).get('artifact',{}).get('path')
 if p and (LIB/p).is_file():cp.append(LIB/p)
for artifact in ['forge','fmlcore','javafmllanguage']:
 suffix='-universal' if artifact=='forge' else ''
 cp.append(LIB/f'net/minecraftforge/{artifact}/{VERSION}/{artifact}-{VERSION}{suffix}.jar')
parser=argparse.ArgumentParser();parser.add_argument('--output',type=Path,default=ROOT/'build/ai-perf-live/probe.jar');args=parser.parse_args()
out=args.output;out.parent.mkdir(parents=True,exist_ok=True)
with tempfile.TemporaryDirectory() as tmp:
 p=Path(tmp);sources=[]
 for name in ['AiPerfProbe','AiFlightProbe','AiResidencyProbe','AiNativeFlightProbe','ControlledAirForce']:
  src=p/(name+'.java');src.write_text(Path(__file__).with_name(name+'.java.txt').read_text(encoding='utf-8-sig'),encoding='utf-8');sources.append(str(src))
 subprocess.run(['javac','-J-Xmx256m','--release','17','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',str(p/'classes'),*sources],check=True,creationflags=subprocess.BELOW_NORMAL_PRIORITY_CLASS if os.name=='nt' else 0)
 with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
  for cls in (p/'classes').rglob('*.class'):z.write(cls,cls.relative_to(p/'classes'))
  z.writestr('META-INF/mods.toml','modLoader="javafml"\nloaderVersion="[47,48)"\nlicense="Test only"\n[[mods]]\nmodId="aiperfprobe"\nversion="1"\ndisplayName="Isolated AI performance probe"\n')
  z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nMixinConfigs: aiperf.mixins.json\n\n')
  z.writestr('aiperf.mixins.json',json.dumps({'required':True,'minVersion':'0.8','package':'aiperf.mixin','compatibilityLevel':'JAVA_17','mixins':['ControlledAirForce']}))
  z.writestr('pack.mcmeta','{"pack":{"pack_format":15,"description":"AI performance test only"}}')
print('built isolated probe',out)
