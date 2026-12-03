"""Associate bounded observed stacks with qualified slow frames; never infer native wait cause."""
import json,re,sys,collections
from pathlib import Path
run=Path(sys.argv[1]);summary=json.loads((run/'rain-frame-summary.json').read_text())
text=(run/'rain-stacks.txt').read_text();parts=re.split(r'(?=^SAMPLE nano=)',text,flags=re.M);samples=[]
for part in parts:
 match=re.match(r'SAMPLE nano=(\d+).*?captureMs=([\d.]+)',part)
 if not match:continue
 kind=('xaeroGlFinish' if 'TextureUploader.uploadTextures' in part and 'glFinish' in part else
       'meshDrawElements' if 'DhGroundMesh.drawOwnedTiers' in part and 'glDrawElements' in part else
       'particleDrawElements' if 'ParticleEngine' in part and 'glDrawElements' in part else 'other')
 samples.append(dict(nano=int(match[1]),captureMs=float(match[2]),kind=kind))
joined=[];counts=collections.Counter()
for row in summary['over50ms']:
 lo=summary['originNano']+row['startMs']*1e6;hi=lo+row['wholeMs']*1e6
 kinds=sorted({s['kind'] for s in samples if lo<=s['nano']<hi})
 label='+'.join(kinds) if kinds else 'noSample';counts[label]+=1
 joined.append(dict(phase=row['phase'],startMs=row['startMs'],wholeMs=row['wholeMs'],witness=kinds))
result=dict(scope='Bounded diagnostic stacks; not uninstrumented performance acceptance. Native draw location does not identify GPU/driver cause.',captureHeader=parts[0].strip(),captured=collections.Counter(s['kind'] for s in samples),qualifiedSlowFrames=len(joined),joinedCounts=counts,frames=joined)
(run/'rain-stack-summary.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8')
print(json.dumps({k:v for k,v in result.items() if k!='frames'},indent=2))
