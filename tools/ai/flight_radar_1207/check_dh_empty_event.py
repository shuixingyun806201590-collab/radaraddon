from pathlib import Path
import os
import subprocess

root = Path(__file__).resolve().parents[3]
out = Path('D:/CodexBuilds/flight-radar-1207/dh-event-check')
out.mkdir(exist_ok=True)
cache = Path('C:/Users/3k9s/.gradle/caches/modules-2/files-2.1')
libs = [next((cache/'org.ow2.asm'/n/'9.5').rglob('*.jar')) for n in ('asm', 'asm-tree')]
libs += [next((cache/'org.apache.logging.log4j'/n/'2.19.0').rglob('*.jar')) for n in ('log4j-api', 'log4j-core')]
dh = Path('D:/CodexBuilds/radar-bench-1129/weather-1203/dh-ab-1205/DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar')
cp = os.pathsep.join(map(str, [out, dh, *libs]))
subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(out),
                str(root/'src/main/java/com/yourname/radaraddon/compat/DhEmptyEventPatch.java'),
                str(Path(__file__).with_name('DhEmptyEventCheck.java'))], check=True)
subprocess.run(['java', '-cp', cp, 'DhEmptyEventCheck', 'patch', str(dh), str(out/'patched')], check=True)
subprocess.run(['java', '-cp', cp, 'DhEmptyEventCheck', 'patch', str(dh), str(out/'compressed'), 'compressed'], check=True)
for role, classpath in [('base', cp), ('candidate', str(out/'patched')+os.pathsep+cp), ('compressed', str(out/'compressed')+os.pathsep+cp)]:
    result = subprocess.run(['java', '-Xint', '-cp', classpath, 'DhEmptyEventCheck', 'check'],
                            capture_output=True, text=True)
    (out/(role+'.txt')).write_text(result.stdout+result.stderr, encoding='utf-8')
    print(role, (result.stdout+result.stderr)[-1800:])
    result.check_returncode()
