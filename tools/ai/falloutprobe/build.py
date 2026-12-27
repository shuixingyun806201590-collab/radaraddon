"""Compile only the opt-in TK-017 observer. Requires mapped game classes and a generated TSrg."""
from pathlib import Path
import argparse, os, shutil, subprocess, zipfile
HERE=Path(__file__).resolve().parent
REPO=HERE.parents[2]
p=argparse.ArgumentParser()
p.add_argument('--out',type=Path,required=True)
p.add_argument('--classpath',type=Path,required=True)
p.add_argument('--classes',type=Path,default=REPO/'build/classes/java/main')
p.add_argument('--heap',type=Path,default=HERE/'HeapProbe.java.txt')
p.add_argument('--fart',type=Path,required=True)
p.add_argument('--fart-wsl',help='Run the standalone remapper under this WSL distribution')
args=p.parse_args()
work=args.out.resolve()
work.mkdir(exist_ok=True,parents=True)
classes=work/"probe-classes"
classes.mkdir(exist_ok=True)
def quote(s):
    return '"'+str(s).replace(chr(92),'/')+'"'
sources=[]
for f in (HERE/"Board.java.txt",HERE/"Town.java.txt",HERE/"SoundWitness.java.txt",HERE/"PoolJob.java.txt",args.heap):
    path=work/f.stem
    shutil.copyfile(f,path)
    sources.append(path)
cp=[str(args.classes)]+args.classpath.read_text(encoding='utf-8-sig').strip().split(os.pathsep)
mapped=next(s for s in cp if '_mapped_official_' in s and s.endswith('.jar'))
javac=['-encoding','UTF-8','-proc:none','-d',classes,'-cp',os.pathsep.join(cp),*sources]
(work/'compile.args').write_text(chr(10).join(map(quote,javac)),encoding='utf-8')
subprocess.run(['javac','-J-Xmx512m','-J-Duser.language=en','-J-XX:ActiveProcessorCount=2','@'+str(work/'compile.args')],cwd=REPO,check=True)
with zipfile.ZipFile(work/'moj.jar','w') as z:
    for name in ['falloutprobe/Board.class','falloutprobe/Town.class','falloutprobe/SoundWitness.class','falloutprobe/PoolJob.class','rainprobe/HeapProbe.class']:
        z.write(classes/name,name)
    z.writestr('pack.mcmeta','{"pack":{"pack_format":15,"description":"TK-017 weather scene probe"}}')
    z.writestr('META-INF/mods.toml','''modLoader="javafml"
loaderVersion="[47,)"
license="All Rights Reserved"
[[mods]]
modId="falloutprobe"
version="1.0"
displayName="TK-017 Fallout Observer"
''')
def native(p):
    path=Path(p).resolve(strict=False)
    if not args.fart_wsl:return str(path)
    return '/mnt/'+path.drive[0].lower()+'/'+path.as_posix()[3:]
prefix=['wsl.exe','-d',args.fart_wsl,'--'] if args.fart_wsl else []
with (work/'map.log').open('wb') as log:
    subprocess.run([*prefix,'java','-Xmx512m','-XX:ActiveProcessorCount=2','-jar',native(args.fart),
        '--input',native(work/'moj.jar'),'--output',native(work/'falloutprobe.jar'),
        '--lib',native(mapped),'--names',native(REPO/'build/createMcpToSrg/output.tsrg'),'--threads','1'],
        stdout=log,stderr=subprocess.STDOUT,cwd=REPO,check=True)
with zipfile.ZipFile(work/'falloutprobe.jar') as z:
    assert b'"pack_format":15' in z.read('pack.mcmeta')
    b=z.read('falloutprobe/Board.class')
    assert b'm_92295_' in b and b'm_91087_' in b and len(z.read('META-INF/mods.toml'))>30
print('compiled TK-017 test mod',work/'falloutprobe.jar')
