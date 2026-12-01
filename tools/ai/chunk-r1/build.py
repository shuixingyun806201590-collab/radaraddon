from pathlib import Path
import os,sys,zipfile,json,hashlib,subprocess
p=Path(__file__).resolve().parent
b=p.parent
sys.path.insert(0,str(b))
from run_isolated_flight import PACK,FORGE,INSTALL
lib=PACK.parents[1]/'libraries'; forge=lib/f'net/minecraftforge/forge/{FORGE}'
profile=json.loads((PACK/(PACK.name+'.json')).read_text(encoding='utf-8-sig'))
base=b/'transition-flight/transition-probe.jar'
cp=[base,Path("D:/5/libs/vs-core-api-2.3.jar"),Path("D:/5/libs/_backup_vs23_valkyrienskies-120-2.3.0-beta.10.jar"), next((INSTALL/'mods').glob('Control Craft*.jar')),next((INSTALL/'mods').glob('create-1.20.1-0*.jar')),Path('D:/5/libs/flywheel-forge-1.20.1-0.6.11-13.jar'),b/'flight-54877af35b5e.jar',forge/f'forge-{FORGE}-client.jar',lib/'net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar',*[lib/i['downloads']['artifact']['path'] for i in profile['libraries'] if i.get('downloads',{}).get('artifact',{}).get('path') and (lib/i['downloads']['artifact']['path']).is_file()],forge/f'forge-{FORGE}-universal.jar',*[lib/f'net/minecraftforge/{kind}/{FORGE}/{kind}-{FORGE}.jar' for kind in ['fmlcore','javafmllanguage']]]
cls=p/'classes';cls.mkdir(exist_ok=True)
sources=list((p/'src').rglob('*.java'))
subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(cls),*map(str,sources)],check=True)
jar=p/'chunk-probe.jar'
with zipfile.ZipFile(base) as src,zipfile.ZipFile(jar,'w') as out:
  for item in src.infolist():
    if (cls/item.filename).is_file():continue
    raw=src.read(item.filename)
    if item.filename=='transition.mixins.json':
      cfg=json.loads(raw);cfg['client'].extend(['ChunkArrival','EntityDraw']);raw=json.dumps(cfg).encode()
    out.writestr(item,raw)
  for f in (p/'ship249').glob('*'):
    if f.suffix in ('.snbt','.tsv','.json'):out.write(f,'ship249/'+f.name,compress_type=zipfile.ZIP_DEFLATED)
  for f in cls.rglob('*.class'):out.write(f,f.relative_to(cls).as_posix(),compress_type=zipfile.ZIP_DEFLATED)
print(jar,hashlib.sha256(jar.read_bytes()).hexdigest())
