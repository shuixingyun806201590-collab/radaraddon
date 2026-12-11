from pathlib import Path
import os,subprocess,zipfile
p=Path(__file__).resolve().parent
b=Path('D:/CodexBuilds/radar-bench-1129/chunk-r1-1201/build.py')
c={'__file__':str(b)}
exec(b.read_text().split('cls=p/')[0],c)
out=p/'probe-classes';out.mkdir(exist_ok=True)
cp=[p/'baseline-529ca4787d33.jar',*c['cp']]
subprocess.run(['javac','--release','17','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,cp)),'-d',str(out),str(p/'FlightPerfProbe.java'),str(p/'FlightStallMonitor.java'),str(p/'FlightHeightValidation.java'),str(p/'FlightIconValidation.java'),str(p/'FlightGpuCapture.java')],check=True)
with zipfile.ZipFile(p/'probe.jar') as jar:
    files={n:jar.read(n) for n in jar.namelist() if not n.endswith('.class')}
with zipfile.ZipFile(p/'probe.jar','w',zipfile.ZIP_DEFLATED) as jar:
    for n,v in files.items():jar.writestr(n,v)
    for f in out.rglob('*.class'):jar.write(f,f.relative_to(out).as_posix())
print('Probe compiled')
