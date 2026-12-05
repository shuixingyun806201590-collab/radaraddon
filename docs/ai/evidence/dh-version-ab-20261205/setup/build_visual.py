from pathlib import Path
import os,sys,subprocess,zipfile,hashlib
P=Path(__file__).resolve().parent;B=P.parent.parent
ctx={'__file__':str(B/'chunk-r1-1201/build.py')};exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],ctx)
base=P.parent/'wholeframe/whole-route-probe.jar'
cp=[base,Path('D:/CodexBuilds/releases/0.1.7.0-20261203-colour-r4-16d879e5/early-warning-0.1.7.0.jar'),*ctx['cp']]
classes=P/'visual-classes';classes.mkdir(exist_ok=True)
subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),str(P/'DhAbVisual.java')],check=True)
with zipfile.ZipFile(base) as src,zipfile.ZipFile(P/'visual-probe.jar','w',compression=zipfile.ZIP_DEFLATED) as out:
 for f in src.infolist():
  if not (classes/f.filename).exists():out.writestr(f,src.read(f.filename))
 for f in classes.rglob('*.class'):out.write(f,f.relative_to(classes).as_posix())
print('Visual only, excluded from FPS comparisons:',hashlib.sha256((P/'visual-probe.jar').read_bytes()).hexdigest())
