from pathlib import Path
import subprocess,os
R=Path(__file__).resolve().parents[3];P=Path(__file__).resolve().parent;B=Path('D:/CodexBuilds/radar-bench-1129')
context={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],context)
out=R/'build/weather-map-timer';out.mkdir(exist_ok=True)
cp=os.pathsep.join(map(str,context['cp']))
src=R/'src/main/java/com/yourname/radaraddon/client/perf'
files=[src/(name+'.java') for name in ['MapUploadQueries','NativeMapUploadQueries','MapUploadTimer']]+[P/'MapUploadTimerCheck.java',P/'MapUploadNativeCheck.java']
subprocess.run(['javac','--release','17','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(out),*map(str,files)],check=True)
outputs=[]
for name in ['MapUploadTimerCheck','MapUploadNativeCheck']:
 r=subprocess.run(['java','-Djava.library.path='+str(B/'isolated-flight-instance/forge-natives'),'-cp',str(out)+os.pathsep+cp,'com.yourname.radaraddon.client.perf.'+name],capture_output=True,text=True,encoding='utf8',errors='replace')
 outputs.append(r.stdout+r.stderr);print(outputs[-1]);assert r.returncode==0
(R/'build/weather-tests/map-upload-timer.txt').write_text('\n'.join(outputs),encoding='utf8')
