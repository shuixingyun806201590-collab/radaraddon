from pathlib import Path
import subprocess,os
R=Path(__file__).resolve().parents[3];P=Path(__file__).resolve().parent;B=Path('D:/CodexBuilds/radar-bench-1129')
context={'__file__':str(B/'chunk-r1-1201/build.py')}
exec((B/'chunk-r1-1201/build.py').read_text().split('cls=p/')[0],context)
out=R/'build/weather-unpack';out.mkdir(exist_ok=True)
cp=os.pathsep.join(map(str,context['cp']))
subprocess.run(['javac','--release','17','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(out),str(P/'PixelUnpackCheck.java'),str(R/'src/main/java/com/yourname/radaraddon/dhground/client/cloud/CloudPixelUnpack.java')],check=True)
r=subprocess.run(['java','-Djava.library.path='+str(B/'isolated-flight-instance/forge-natives'),'-cp',str(out)+os.pathsep+cp,'com.yourname.radaraddon.dhground.client.cloud.PixelUnpackCheck'],capture_output=True,text=True)
(R/'build/weather-tests/pixel-unpack-test.txt').write_text(r.stdout+r.stderr,encoding='utf8');print(r.stdout+r.stderr);assert r.returncode==0
