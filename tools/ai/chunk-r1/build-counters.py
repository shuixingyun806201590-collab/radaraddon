"""Add optional non-performance counterexamples without changing the frozen performance probe."""
from pathlib import Path
import hashlib,os,subprocess,zipfile
root=Path(__file__).resolve().parent
# Reuse only the dependency discovery portion; it precedes compilation and jar mutation.
prefix=(root/'build.py').read_text(encoding='utf8').split("cls=p/'classes';",1)[0]
assert 'subprocess.run(' not in prefix and "cp=[" in prefix
scope={'__file__':str(root/'build.py')}
exec(compile(prefix,str(root/'build.py'),'exec'),scope)
out=root/'classes-counter';out.mkdir(exist_ok=True)
cp=[root/'chunk-probe.jar',root/'baseline-179b4c7cc.jar',*scope['cp']]
result=subprocess.run(['javac','-J-Duser.language=en','-J-Duser.country=US','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(out),*map(str,(root/'counter-src').rglob('*.java'))])
if result.returncode:raise SystemExit(result.returncode)
jar=root/'counter-probe.jar'
with zipfile.ZipFile(root/'chunk-probe.jar') as base,zipfile.ZipFile(jar,'w') as dest:
    for entry in base.infolist():dest.writestr(entry,base.read(entry.filename))
    for f in out.rglob('*.class'):dest.write(f,f.relative_to(out).as_posix(),compress_type=zipfile.ZIP_DEFLATED)
print(jar,hashlib.sha256(jar.read_bytes()).hexdigest())
