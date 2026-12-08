from pathlib import Path
import os,subprocess,zipfile
B=Path('D:/CodexBuilds/radar-bench-1129');P=Path(__file__).resolve().parent
context={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],context)
jar=Path('D:/CodexBuilds/radar-claude-1202/build/libs/early-warning-0.1.7.0.jar')
cp=[jar,*context['cp']];classes=P/'batch-classes';classes.mkdir(exist_ok=True)
src=P/'batch-src/CraftFlightProbe.java'
result=subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),*[str(src.parent/n) for n in ('CraftFlightProbe.java','AeroMixin.java','AeroRecorder.java','FlightRadarProbe.java','CarrierHullProbe.java','HudAltMixin.java','HudInputCheck.java')]])
if result.returncode:raise SystemExit(result.returncode)
with zipfile.ZipFile(P/'batch-probe.jar','w',compression=zipfile.ZIP_DEFLATED) as z:
 z.writestr('META-INF/mods.toml','modLoader="javafml"\nloaderVersion="[47,)"\nlicense="All Rights Reserved"\n[[mods]]\nmodId="hsebenchprobe"\nversion="1.0"\ndisplayName="F15 actual control acceptance"\n')
 z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nMixinConfigs: f15bench.mixins.json\n\n')
 z.writestr('f15bench.mixins.json','{"required":true,"package":"f15bench.mixin","compatibilityLevel":"JAVA_17","mixins":["AeroMixin"],"client":["HudAltMixin"]}')
 z.writestr('pack.mcmeta','{"pack":{"pack_format":15,"description":"F15 probe"}}')
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
print('probe ready')
