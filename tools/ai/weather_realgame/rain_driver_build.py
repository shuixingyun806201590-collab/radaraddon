from pathlib import Path
import os,sys,subprocess,zipfile
P=Path(__file__).resolve().parent;B=P.parent
context={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],context)
cp=[Path(sys.argv[1]),*context['cp']]
classes=P/'rain-driver-diagnostic-classes';classes.mkdir(exist_ok=True)
subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),str(P/'RainDriverDiagnostic.java'),str(P/'RainStallWatch.java'),str(P/'RainDriverWatch.java')],check=True)
with zipfile.ZipFile(P/'rain-driver-diagnostic-probe.jar','w',compression=zipfile.ZIP_DEFLATED) as z:
 z.writestr('META-INF/mods.toml','''modLoader="javafml"
loaderVersion="[47,)"
license="All Rights Reserved"
[[mods]]
modId="hsebenchprobe"
version="1.0"
displayName="Isolated Weather Acceptance"
''')
 z.writestr('pack.mcmeta','{"pack":{"pack_format":15,"description":"Isolated weather acceptance"}}')
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
print('Weather probe compiled')
