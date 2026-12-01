from pathlib import Path
import os,subprocess,zipfile,hashlib
P=Path(__file__).resolve().parent
old=P.parent/'chunk-r1-1201'
# Reuse only the proven SRG dependency declaration, not its build or jar mutation.
context={'__file__':str(old/'build.py')}
exec((old/'build.py').read_text().split('cls=p/')[0],context)
base=old/'chunk-probe.jar'
cp=[base,*context['cp']]
classes=P/'probe-classes';classes.mkdir(exist_ok=True)
subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),str(P/'RenderWitness.java')],check=True)
jar=P/'render-probe.jar'
with zipfile.ZipFile(base) as src,zipfile.ZipFile(jar,'w',compression=zipfile.ZIP_DEFLATED) as out:
    for item in src.infolist():out.writestr(item,src.read(item.filename))
    for item in classes.rglob('*.class'):out.write(item,item.relative_to(classes).as_posix())
print(jar,hashlib.sha256(jar.read_bytes()).hexdigest())
