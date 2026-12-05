from pathlib import Path
import csv,json,datetime
P=Path(__file__).resolve().parent;out=[]
for label in ['A1','B1r','B2','A2','A3','B3']:
 run=Path(json.loads((P/(label+'-result.json')).read_text())['run']);slow=json.loads((run/'slow-segments.json').read_text())
 for r in csv.DictReader((run/'dh-waits.tsv').open(),delimiter='\t'):
  if r['thread']!='Render thread':continue
  start=datetime.datetime.fromisoformat(r['startUtc'].replace('Z','+00:00')).timestamp()*1000;end=start+float(r['durationMs']);st=r['stack'];lower=st.lower();owner='DH' if 'distanthorizons' in lower else 'Flywheel' if 'flywheel' in lower else 'VS' if 'valkyrienskies' in lower else 'other'
  overlap=[dict(row=f['row'],phase=f['phase'],frameMs=f['ms'],overlapMs=max(0,min(end,f['utcEnd'])-max(start,f['utcBegin']))) for f in slow if start<f['utcEnd'] and end>f['utcBegin']]
  out.append(dict(label=label,kind=r['kind'],durationMs=float(r['durationMs']),startUtc=r['startUtc'],pathOwner=owner,stack=st.split(';'),overlappingSlowFrames=overlap))
(P/'stall-evidence.json').write_text(json.dumps(out,indent=2))
for r in out:print(r['label'],r['kind'],r['durationMs'],r['pathOwner'],r['overlappingSlowFrames'])
