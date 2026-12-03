from pathlib import Path
import os,sys,subprocess,zipfile,json
P=Path(__file__).resolve().parent;B=P.parent
context={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],context)
cp=[Path(sys.argv[1]),*context['cp']]
classes=P/'rain-coverage-diagnostic-classes';classes.mkdir(exist_ok=True)
subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),*[str(P/name) for name in ['RainCoverageDiagnostic.java','WeatherCosts.java','CoverageTiming.java']]],check=True)
with zipfile.ZipFile(P/'rain-coverage-diagnostic-probe.jar','w',compression=zipfile.ZIP_DEFLATED) as z:
 z.writestr('META-INF/mods.toml','''modLoader="javafml"
loaderVersion="[47,)"
license="All Rights Reserved"
[[mods]]
modId="hsebenchprobe"
version="1.0"
displayName="Isolated Weather Acceptance"
''')
 z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nMixinConfigs: weatherbench.mixins.json\n\n')
 z.writestr('weatherbench.mixins.json',json.dumps({'required':True,'minVersion':'0.8','package':'weathercost.mixin','compatibilityLevel':'JAVA_17','client':['CoverageTiming'],'injectors':{'defaultRequire':1}}))
 z.writestr('pack.mcmeta' ,'{"pack":{"pack_format":15,"description":"Isolated weather acceptance"}}')
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
print('Weather probe compiled')
