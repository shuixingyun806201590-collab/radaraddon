from pathlib import Path
import subprocess,zipfile,os
P=Path(__file__).resolve().parent;B=Path('D:/CodexBuilds/radar-bench-1129');c={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],c)
out=P/'radar-classes';out.mkdir(exist_ok=True)
cp=os.pathsep.join(map(str,[P/'candidate-eca12e17a.jar',*c['cp'],*Path('D:/CodexBuilds/radar-claude-1202/libs').glob('*geckolib*.jar'),* (c['PACK']/'mods').glob('*geckolib*.jar')]))
r=subprocess.run(['javac','-encoding','UTF-8','--release','17','-proc:none','-cp',cp,'-d',str(out),str(P/'radar-src/RadarAcceptance.java')],capture_output=True,text=True,errors='replace')
if r.returncode:print(r.stderr[-2500:]);raise SystemExit(r.returncode)
with zipfile.ZipFile(P/'radar-probe.jar','w',compression=zipfile.ZIP_DEFLATED) as z:
 z.writestr('META-INF/mods.toml','modLoader="javafml"\nloaderVersion="[47,)"\nlicense="All Rights Reserved"\n[[mods]]\nmodId="hsebenchprobe"\nversion="1.0"\ndisplayName="Radar live acceptance"\n')
 z.writestr('pack.mcmeta','{"pack":{"pack_format":15,"description":"Radar probe"}}')
 for f in out.rglob('*.class'):z.write(f,f.relative_to(out).as_posix())
s=(P/'launch_batch.py').read_text(encoding='utf-8').replace("str(P/'batch-probe.jar')","str(P/'radar-probe.jar')")
(P/'launch_radar.py').write_text(s,encoding='utf-8');print('radar probe ready')
