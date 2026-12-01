"""Describe all measured >50 ms frames; overlap is evidence, not full attribution."""
from pathlib import Path
from datetime import datetime
import csv,json,re,statistics
P=Path(__file__).resolve().parent
data=json.loads((P/'series.json').read_text())
assert len(data['runs'])==6
phases={'down1','low1','up1','high1','down2','low2','up2','high2'}
rows=[]
for entry in data['runs']:
    run=Path(entry['result']['run'])
    session=dict(line.split('=',1) for line in (run/'session.txt').read_text().splitlines())
    offset=int(session['monoNanos'])-int(session['epochMillis'])*1_000_000
    pauses=[]
    for line in (run/'game/bench-safepoint.log').read_text().splitlines():
        match=re.search(r'^\[([^]]+)\].*Total: (\d+) ns',line)
        if match and int(match[2])>3_000_000:
            end=round(datetime.fromisoformat(match[1].replace('Z','+00:00')).timestamp()*1e9)+offset
            pauses.append((end-int(match[2]),end))
    for frame in csv.DictReader((run/'frames.csv').open()):
        if frame['phase'] not in phases or float(frame['frameMs'])<=50:continue
        end=int(frame['nano']);start=end-round(float(frame['frameMs'])*1e6)
        overlap=sum(max(0,min(end,b)-max(start,a)) for a,b in pauses)/1e6
        rows.append(dict(pair=entry['pair'],role=entry['role'],phase=frame['phase'],serverTick=int(frame['serverTick']),frameMs=float(frame['frameMs']),safepointOverlapMs=round(overlap,3)))
with (P/'long-frames.csv').open('w',newline='') as f:
    writer=csv.DictWriter(f,fieldnames=['pair','role','phase','serverTick','frameMs','safepointOverlapMs']);writer.writeheader();writer.writerows(rows)
report={role:dict(count=sum(r['role']==role for r in rows),overlapCount=sum(r['role']==role and r['safepointOverlapMs']>0 for r in rows),overlapAtLeastHalfCount=sum(r['role']==role and r['safepointOverlapMs']>=r['frameMs']/2 for r in rows)) for role in ('base','candidate')}
(P/'long-frames.json').write_text(json.dumps(report,indent=2)+'\n')
print(json.dumps(report,indent=2))
