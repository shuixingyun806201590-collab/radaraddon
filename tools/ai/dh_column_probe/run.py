# Isolated DH probe. Takes read-only inputs and creates a fresh output directory.
import argparse, hashlib, os, subprocess, tempfile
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
def run(command):
    r=subprocess.run(command,cwd=work,timeout=65)
    if r.returncode: raise SystemExit(r.returncode)
run(['javac','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(work),*map(str,root.glob('*.java')),
     str(root.parents[2]/'src/main/java/com/yourname/radaraddon/dhground/DhGroundObjectChunk.java')])
for cls in ['Patch','Probe']:
    run(['java','-ea','-XX:ActiveProcessorCount=4','-Xmx768m','-cp',cp,cls])
assert (work/'baseline.png').read_bytes()==(work/'restored.png').read_bytes()
assert (work/'temporary.png').read_bytes()!=(work/'restored.png').read_bytes()
if hashlib.sha256(dh.read_bytes()).hexdigest()!='e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2':
    raise SystemExit('DH changed')
print('PASS pixel restoration, unchanged input jar')
