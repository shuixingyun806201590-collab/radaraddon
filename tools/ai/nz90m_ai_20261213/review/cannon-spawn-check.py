#!/usr/bin/env python3
"""Independently reconcile N90M's original barrel and fixed upstream CBC spawn calculation."""
from pathlib import Path
import hashlib,json,re,sys
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
sys.path.insert(0,str(ROOT/'tools/ai'))
from vmod_contraptions import read_vschem

raw=(ROOT/'tools/ai/fixtures/guards/N90M_.vschem').read_bytes()
source=read_vschem(raw);palette=source['blockPalette'][1][1]
cells={tuple(b[k][1] for k in 'xyz'):palette[b['pid'][1]]['Name'][1]
       for b in next(iter(source['gridData'][1].values()))[1][1]}
mount=next(p for p,name in cells.items() if name=='createbigcannons:cannon_mount')
anchor=(mount[0],mount[1]+2,mount[2])
bore={p for p,name in cells.items() if 'cannon_barrel' in name or 'cannon_chamber' in name}
direction=(-1,0,0)
current=anchor;visited=[]
# The actual native fireShot loop advances currentPos at its bottom, so the final
# currentPos already points to the first air cell beyond the last barrel.
while current in bore:
    visited.append(current)
    current=tuple(a+b for a,b in zip(current,direction))
projectile_center=tuple(c+d+.5-2*d for c,d in zip(current,direction))
anchor_center=tuple(c+.5 for c in anchor)
expected=sum((p-a)*d for p,a,d in zip(projectile_center,anchor_center,direction))
assert len(visited)==10 and visited[-1]==(-7,0,0) and current==(-8,0,0)
assert expected==9
upstream=json.loads((HERE/'cbc-mounted-reference.json').read_text())
upstream_blob=hashlib.sha1(b'blob '+str(len(upstream['content'].encode())).encode()+b'\0'+upstream['content'].encode()).hexdigest()
assert upstream_blob==upstream['sha']=='9816cfee136ed2574d3dbd1dc95557e1182ac639'
def offset(text):
    args=re.search(r'new GroundGunSpec\((.*?)\);',text,re.S).group(1).split(',')
    return float(args[-2])
path=ROOT/'src/main/java/com/yourname/radaraddon/ai/ground/guards/GroundGuardCannon.java'
actual=offset(path.read_text())
before=json.loads((HERE/'cannon-offset-before.json').read_text())
old=offset(before['content'])
report={'upstream':{'repo':upstream['repository'],'ref':upstream['ref'],'blob':upstream_blob,'url':upstream['url']},
        'originalFixtureSha256':hashlib.sha256(raw).hexdigest(),'anchor':anchor,'boreCells':visited,
        'firstEmptyCell':current,'nativeProjectileCenter':projectile_center,'nativeOffset':expected,
        'currentOffset':actual,'preReviewOffset':old,'currentPassed':actual==expected,
        'preReviewCounterexampleRejected':old!=expected,
        'currentSourceSha256':hashlib.sha256(path.read_bytes()).hexdigest(),
        'boundary':'Independent immutable VMod geometry and fixed upstream CBC 5.8.3 source contract. Edited mod binary is unavailable; not native game execution.'}
(HERE/'cannon-spawn-result.json').write_text(json.dumps(report,indent=2)+'\n')
print(json.dumps({k:report[k] for k in ['nativeOffset','currentOffset','preReviewOffset','currentPassed','preReviewCounterexampleRejected']}))
assert actual==expected,'N90M solver/friendly-path origin must match CBC native projectile spawn point'
