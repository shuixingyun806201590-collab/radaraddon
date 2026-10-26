"""Standalone VS 2.3 native collision regression probe; never starts Minecraft.
Reads the user's local VS/Kotlin/standard-library jars; extracts native dependencies
only into --output. Third-party jars/DLLs are NOT source files to commit.
"""
from pathlib import Path
import argparse, hashlib, json, os, re, shutil, subprocess, sys, zipfile

CASES = [
    ([0,2,2,2], 'passes_through'),
    ([4096,2,2,2], 'works'),
    ([0,8,8,64], 'freezes'),
    ([4096,8,8,64], 'works'),
    ([4096,16,16,64], 'freezes'),
    ([8192,16,16,64], 'freezes'),
    ([16384,16,16,64], 'works'),
    ([4096,32,16,128], 'freezes'),
    ([16384,32,16,128], 'freezes'),
    ([65536,32,16,128], 'works'),
    ([4096,32,16,128,'hollow',15], 'freezes'),
    ([8192,32,16,128,'hollow',15], 'freezes'),
    ([16384,32,16,128,'hollow',15], 'works'),
    ([65536,32,16,128,'hollow',15], 'works'),
    ([4096,32,16,128,'hollow',15,65536], 'recovers'),
    ([16384,64,32,128,'hollow',15], 'freezes'),
    ([65536,64,32,128,'hollow',15], 'works'),
]

def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--runtime',type=Path,required=True)
    ap.add_argument('--output',type=Path,required=True)
    ap.add_argument('--jdk',type=Path,help='JDK installation root (Java 17)')
    ap.add_argument('--case',type=int,choices=range(1,len(CASES)+1),help='Run only this 1-based case number')
    a=ap.parse_args()
    out=a.output.resolve();out.mkdir(parents=True,exist_ok=True)
    runtime=a.runtime.resolve(); libs=runtime.parent.parent/'libraries'
    vs=runtime/'mods/valkyrienskies-120-2.3.0-beta.10.jar'
    kotlin=runtime/'mods/kotlinforforge-4.11.0-all.jar'
    joml=libs/'org/joml/joml/1.10.5/joml-1.10.5.jar'
    fastutil=libs/'it/unimi/dsi/fastutil/8.5.9/fastutil-8.5.9.jar'
    for f in [vs,kotlin,joml,fastutil]:
        if not f.is_file():ap.error('Missing exact tested dependency: '+str(f))
    java=str(a.jdk/'bin/java.exe') if a.jdk else shutil.which('java')
    javac=str(a.jdk/'bin/javac.exe') if a.jdk else shutil.which('javac')
    if not java or not javac:ap.error('Pass --jdk pointing to a JDK 17 installation')
    dll=out/'KrunchJni64.dll'; prim=out/'joml-primitives-1.10.0.jar'
    with zipfile.ZipFile(vs) as z:
        dll.write_bytes(z.read('KrunchJni64.dll'))
        prim.write_bytes(z.read('META-INF/jars/joml-primitives-1.10.0.jar'))
    provenance={str(f):hashlib.sha256(f.read_bytes()).hexdigest() for f in [vs,kotlin,joml,fastutil,dll,prim]}
    cp=os.pathsep.join(map(str,[out,vs,kotlin,joml,fastutil,prim]))
    source=Path(__file__).with_name('NativeProbe.java')
    subprocess.run([javac,'-encoding','UTF-8','-cp',cp,'-d',str(out),str(source)],check=True)
    results=[]
    for number,(case,expected) in enumerate(CASES,1):
        if a.case and number!=a.case:continue
        command=[java,'-Xmx512m','-Djava.library.path='+str(out),'-cp',cp,'NativeProbe']+list(map(str,case))
        r=subprocess.run(command,capture_output=True,text=True,encoding='utf-8',errors='replace',timeout=60,cwd=out)
        log=out/(f'{number:02}_'+ '_'.join(map(str,case))+'.txt');log.write_text(r.stdout+r.stderr,encoding='utf-8')
        if r.returncode:raise RuntimeError(f'Native process failed; see {log}')
        line=next(x for x in r.stdout.splitlines() if x.startswith('RESULT '))
        row=dict(re.findall(r'(\w+)=([^ ]+)',line))
        frozen=int(row['frozenAt']);sep=float(row['finalSep']);minsep=float(row['minSep'])
        if expected=='freezes':ok=frozen>0 and sep==case[1]+2 if len(case)==4 else frozen>0 and sep>0
        elif expected=='passes_through':ok=minsep<0 and sep<0
        elif expected=='recovers':ok=frozen>0 and sep>50.019232+5
        else:ok=frozen<0 and sep>case[1]+5
        if expected=='works' and len(case)==4:ok=ok and minsep>=case[1]-0.02
        w,h,l=case[1:4];voxels=w*h*l
        if 'hollow' in case:voxels-=(w-2)*(h-2)*(l-2)
        row.update(number=number,expected=expected,assertion_pass=ok,voxels_each=voxels,voxels_total=2*voxels,raw_log=str(log))
        results.append(row)
        print(f'{number:02} '+('PASS' if ok else 'FAIL')+' expected='+expected+' '+line,flush=True)
    report={'provenance_sha256':provenance,'cases':results,'all_pass':all(r['assertion_pass'] for r in results)}
    (out/'results.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
    if not report['all_pass']:raise SystemExit(1)
    print(f'PASS {len(results)} native scenarios (expected old-engine defects included)')

if __name__=='__main__':main()
