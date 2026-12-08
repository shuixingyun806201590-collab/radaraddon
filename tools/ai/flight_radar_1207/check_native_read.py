from pathlib import Path
import os,subprocess,zipfile
B=Path('D:/CodexBuilds/radar-bench-1129');P=Path(__file__).resolve().parent
context={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],context)
out=P/'native-read';out.mkdir(exist_ok=True)
vs=Path('D:/CodexBuilds/radar-claude-1202/libs/_backup_vs23_valkyrienskies-120-2.3.0-beta.10.jar')
with zipfile.ZipFile(vs) as z:(out/'KrunchJni64.dll').write_bytes(z.read('KrunchJni64.dll'))
cp=[out,*context['cp']]
pack=context['PACK']
for p in [vs,*(pack/'mods').glob('*kotlin*.jar')]:
 cp.append(p)
 with zipfile.ZipFile(p) as z:
  for n in z.namelist():
   if n.endswith('.jar'):
    dest=out/Path(n).name;dest.write_bytes(z.read(n));cp.append(dest)
classpath=os.pathsep.join(map(str,cp))
src=Path('D:/CodexBuilds/radar-claude-1202/tools/ai/ShipVoxelReadProbe.java')
r=subprocess.run(['javac','--release','17','-proc:none','-cp',classpath,'-d',str(out),str(src),*[str(Path('D:/CodexBuilds/radar-claude-1202/src/main/java/com/yourname/radaraddon/vs2')/n) for n in ['NativeVoxelRay.java','NativeVoxelRayHit.java','VoxelShapeRay.java']]],capture_output=True,text=True,errors='replace')
if r.returncode: print(r.stderr[-2500:]);raise SystemExit(r.returncode)
r=subprocess.run(['java','-Xmx256m','-Djava.library.path='+str(out),'-cp',classpath,'ShipVoxelReadProbe'],capture_output=True,text=True,errors='replace')
(out/'result.txt').write_text(r.stdout+r.stderr,encoding='utf-8');print((r.stdout+r.stderr)[-3500:]);raise SystemExit(r.returncode)
