"""Locate stalls without removing them from formal scoring or inferring a stack."""
from pathlib import Path
import csv,json,datetime
P=Path(__file__).resolve().parent
d=json.loads((P/'series.json').read_text());out=[]
for entry in d['runs']:
    r=Path(entry['result']['run']);session=dict(x.split('=',1) for x in (r/'session.txt').read_text().splitlines())
    frames=[x for x in csv.DictReader((r/'frames.csv').open()) if x['phase'] in entry['result']['phases']]
    ticks=[x for x in csv.DictReader((r/'ticks.csv').open()) if x['phase'] in entry['result']['phases']]
    top=sorted(frames,key=lambda x:float(x['frameMs']),reverse=True)[:10]
    for frame in top:
        end=int(frame['nano']);start=end-round(float(frame['frameMs'])*1e6)
        frame['overlappingServerTicks']=[dict(worldTick=int(t['worldTick']),routeTick=int(t['routeTick']),workMs=(int(t['endNano'])-int(t['startNano']))/1e6,newChunks=int(t['newChunks'])) for t in ticks if start<int(t['endNano']) and end>int(t['startNano'])]
        epoch=(end-int(session['monoNanos']))/1e9+int(session['epochMillis'])/1000
        frame['localEndTime']=datetime.datetime.fromtimestamp(epoch).isoformat()
    out.append(dict(pair=entry['pair'],role=entry['role'],run=str(r),maxServerWorkMs=max((int(t['endNano'])-int(t['startNano']))/1e6 for t in ticks),frames=top))
(P/'long-frame-evidence.json').write_text(json.dumps(out,indent=2)+'\n')
print('Archived longest frames with overlapping server work; no causal stack inference.')
