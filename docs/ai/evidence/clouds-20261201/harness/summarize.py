"""Each frame interval is attributed to the phase at its end; separately align exact gate/tick timing in JFR."""
import csv
from collections import Counter
import math
from pathlib import Path
import sys

def p95(a):
    return sorted(a)[math.ceil(len(a)*.95)-1] if a else float('nan')

def main(path):
    root=Path(path)
    rows=list(csv.DictReader((root/'ticks.csv').open(encoding='utf8')))
    frames=list(csv.DictReader((root/'frames.csv').open(encoding='utf8')))
    sess=dict(line.split('=',1) for line in (root/'session.txt').read_text(encoding='utf8').splitlines())
    valid=sess['result']=='END'
    out=[sess['result'],f"server samples {len(rows)}, client frames {len(frames)}, approach fresh unloaded fast ticks {sess['approachFreshFastTicks']}"]
    hist=[]
    for cycle in (1,2):
        phases=[p+str(cycle) for p in ('down','low','up','high')]
        for ph in phases:
            t=[r for r in rows if r['phase']==ph]; f=[r for r in frames[1:] if r['phase']==ph]
            if not t:valid=False;out.append(ph+' NO SERVER SAMPLES');continue
            speed=[float(r['actualMps']) for r in t]
            ms=[(int(r['endNano'])-int(r['startNano']))/1e6 for r in t]
            fim=[float(r['frameMs']) for r in f]
            fresh=sum(r['freshRegion']=='1' for r in t)
            missing=sum(r['freshRegion']=='1' and r['chunkLoaded']=='0' and r['chunkTicking']=='0' for r in t)
            realview=sum(r['thirdPersonMounted']=='1' for r in f)
            stageOK=len(f)>=2 and realview==len(f) and fresh>0
            if ph.startswith('low'):stageOK &= min(speed)<30 and any(r['tooFast']=='0' for r in t)
            if ph.startswith('high'):stageOK &= max(speed)>150 and any(r['tooFast']=='1' for r in t) and missing>0
            if ph.startswith('up'):stageOK &= min(speed)<35 and max(speed)>150
            if ph.startswith('down'):
                # Route command changes at a tick boundary; the mounted ship can cross 35 m/s
                # on the next low-phase sample. Fixed three-tick boundary window, both A/B.
                following=[r for r in rows if r['phase']=='low'+str(cycle)][:3]
                crossing=speed+[float(r['actualMps']) for r in following]
                stageOK &= min(crossing)<35 and max(speed)>150
                out.append(f"{ph} boundary3MinMps={min(crossing):.2f}")
            valid &= stageOK
            out.append(f"{ph} ticks={len(t)} realMps={min(speed):.2f}..{max(speed):.2f} fresh={fresh} cold={missing} gate={dict(Counter(r['tooFast'] for r in t))} frames={len(f)} mounted={realview} frameP95={p95(fim):.2f} frameMax={max(fim,default=0):.2f} frameOver50={sum(v>50 for v in fim)} msptP95={p95(ms):.2f} msptMax={max(ms):.2f} sampled={'yes' if stageOK else 'incomplete'}")
        for prev,cur in zip(rows,rows[1:]):
            if cur['phase'] in phases and cur['tooFast']!=prev['tooFast']:
                line=f"gate {prev['tooFast']}->{cur['tooFast']} worldTick={cur['worldTick']} phase={cur['phase']} actual={cur['actualMps']} north={cur['north']} endNano={cur['endNano']}";out.append(line)
                hist.append((cycle,prev['tooFast'],cur['tooFast']))
        for a,b in [('1','0'),('0','1')]:
            valid &= (cycle,a,b) in hist
    out.append('ROUTE_QUALIFIED='+str(bool(valid)))
    (root/'summary.txt').write_text('\n'.join(out)+'\n',encoding='utf8')
    print('\n'.join(out));return 0 if valid else 3
if __name__=='__main__':sys.exit(main(sys.argv[1]))

