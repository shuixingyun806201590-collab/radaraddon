"""Server CPU samples, waits and GC pauses for exact bridge spawn calls."""
from pathlib import Path
from collections import Counter,defaultdict
import json,re
ROOT=Path(__file__).resolve().parents[3];OUT=ROOT/'build/ai-perf-live/run'
events=defaultdict(list)
for line in (OUT/'window-events.jsonl').open(encoding='utf8'):
 e=json.loads(line)
 if e['phase'].startswith('spawn'):events[e['phase']].append(e)
result=[]
for line in (OUT/'probe.log').read_text(encoding='utf8').splitlines():
 m=re.match(r'(\d+) SPAWN id=(\d+) count=(\d+) milliseconds=([\d.]+)',line)
 if not m:continue
 count=int(m[3]);phase='spawn'+str(count);rows=events[phase];cpu=Counter(tuple(e['stack']) for e in rows if e['thread']=='Server thread' and e['event'].endswith('Sample'))
 waits=sorted([e for e in rows if e['thread']=='Server thread' and not e['event'].endswith('Sample') and e['overlap_ms']>=5],key=lambda e:-e['overlap_ms'])
 gc=[e for e in rows if e['event']=='jdk.GCPhasePause']
 row={'count':count,'id':int(m[2]),'ms':float(m[4]),'gc_pause_ms':sum(e['overlap_ms'] for e in gc),'server_samples':sum(cpu.values()),'samples':[{'n':n,'stack':list(st)} for st,n in cpu.most_common(8)],'waits':waits[:10]};result.append(row)
 print('spawn',count,'ms',round(row['ms'],1),'CPU samples',row['server_samples'],'GCpauseMs',round(row['gc_pause_ms'],1))
 for e in waits[:2]:print(' wait',round(e['overlap_ms'],1),'ms',e['event'],' > '.join(e['stack'][:10]))
 for st,n in cpu.most_common(2):print(' CPU',n,' > '.join(st[:8]))
(OUT/'spawn-summary.json').write_text(json.dumps(result,indent=2),encoding='utf8')
