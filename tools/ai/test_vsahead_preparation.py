"""Native VS voxel equivalence and concurrency. Uses installed jars, no Minecraft launch."""
from pathlib import Path
import argparse, os, subprocess, tempfile, zipfile, hashlib, json
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('--game-dir',type=Path,required=True);p.add_argument('--jdk',type=Path,required=True);a=p.parse_args()
vs=a.game_dir/'mods/valkyrienskies-120-2.3.0-beta.10.jar';kotlin=a.game_dir/'mods/kotlinforforge-4.11.0-all.jar'
with tempfile.TemporaryDirectory(prefix='vsahead-assembly-') as td:
    tmp=Path(td); cp=[vs,kotlin]
    with zipfile.ZipFile(vs) as z:
        entry=next(n for n in z.namelist() if n.startswith('META-INF/jars/api-') and n.endswith('.jar'))
        api=tmp/'vs-api.jar';api.write_bytes(z.read(entry));cp.append(api)
    source=ROOT/'src/main/java/com/yourname/radaraddon/vs2'
    files=[source/(n+'.java') for n in ['VsAheadColumn','VsAheadBuilderFactory','VsAheadPrepared','VsAheadPreparation']]
    files.append(ROOT/'tools/ai/vspeed2/VsAheadPreparationCheck.java')
    subprocess.run([str(a.jdk/'bin/javac.exe'),'--release','17','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',str(tmp),*map(str,files)],check=True)
    subprocess.run([str(a.jdk/'bin/java.exe'),'-Xmx256m','-cp',os.pathsep.join(map(str,[tmp,*cp])),'com.yourname.radaraddon.vs2.VsAheadPreparationCheck'],check=True)
print(json.dumps({'vsSha256':hashlib.sha256(vs.read_bytes()).hexdigest(),'kotlinSha256':hashlib.sha256(kotlin.read_bytes()).hexdigest()}))
