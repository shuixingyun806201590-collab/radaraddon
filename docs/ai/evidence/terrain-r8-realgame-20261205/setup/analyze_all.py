from pathlib import Path
import json,subprocess,sys,csv,re
P=Path(__file__).resolve().parent;B=P.parent;java='C:/Users/3k9s/AppData/Roaming/.minecraft/runtime/java-runtime-delta/bin/java.exe'
for label in ['A1','B1','B2','A2','A3','B3']:
 run=Path(json.loads((P/(label+'-result.json')).read_text())['run'])
 for src in [B/'dh-ab-1205/DhAbJfr.java',P/'MeasuredJfr.java']:
  subprocess.run([java,str(src),str(run)],check=True)
subprocess.run([sys.executable,str(P/'compare.py')],check=True)
subprocess.run([sys.executable,str(P/'stall_evidence.py')],check=True)
if '--perf-only' in sys.argv:raise SystemExit(0)
r=Path(json.loads((P/'diagnostic.json').read_text())['run'])
source='D:/CodexBuilds/radar-claude-1202/tools/ai/memory_pressure/MemoryPressureRead.java'
subprocess.run([java,source,str(r/'memory-pressure.jfr'),str(P/'diagnostic-export')],check=True)
clock=re.search(r'utcMillis=(\d+) nano=(\d+)',(r/'whole-summary.txt').read_text());epoch,nano=map(int,clock.groups())
points=[int(x['nano']) for x in csv.DictReader((r/'whole-frame.csv').open()) if x['marker']=='runBegin' and 1<=int(x['phase'])<=8]
start=epoch+(min(points)-nano)//1000000;end=epoch+(max(points)-nano)//1000000+1
subprocess.run([java,source,str(r/'memory-pressure.jfr'),str(P/'diagnostic-measured'),str(start),str(end)],check=True)
(P/'diagnostic-window.json').write_text(json.dumps(dict(fromEpochMs=start,toEpochMs=end,phase='1..8'),indent=2))
print('ANALYSIS_COMPLETE',flush=True)
