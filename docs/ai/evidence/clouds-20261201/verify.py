"""Offline audit of the six published runs; no Minecraft or third-party packages needed."""
from pathlib import Path
import csv,hashlib,json,sys
p=Path(__file__).resolve().parent
sys.path.insert(0,str(p/'harness'))
from score import frames_summary,tick_summary
manifest=json.loads((p/'SHA256SUMS.json').read_text())
for name,expected in manifest.items():
 assert hashlib.sha256((p/name).read_bytes()).hexdigest()==expected,name
data=json.loads((p/'comparison-release-flight-94c1ef2b988c.json').read_text())
for row in data:
 run=p/'runs'/row['run'].replace('\\','/').rsplit('/',1)[-1]
 frames=list(csv.DictReader((run/'frames.csv').open()))
 ticks=list(csv.DictReader((run/'ticks.csv').open()))
 frames=[r for r in frames[1:] if r['phase'] not in ('approach','ended')]
 ticks=[r for r in ticks if r['phase'] not in ('approach','ended')]
 actual=frames_summary([float(r['frameMs']) for r in frames])
 server=tick_summary([(int(r['endNano'])-int(r['startNano']))/1e6 for r in ticks],[(int(b['startNano'])-int(a['startNano']))/1e6 for a,b in zip(ticks,ticks[1:])])
 assert actual==row['frames'],run
 assert server==row['server'],run
 assert 'result=END' in (run/'session.txt').read_text()
 assert 'ROUTE_QUALIFIED=True' in (run/'summary.txt').read_text()
 print(run.name,'low',actual['fps1pctLow'],'max_ms',actual['worstMs'],'TPS',server['tps'])
print('PASS: hashes and all six raw frame/tick summaries match. This is NOT a release pass.')
