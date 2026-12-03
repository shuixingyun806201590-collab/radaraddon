"""Summarize frozen whole-frame flight records; never add overlapping stages."""
import csv,json,math,re,statistics,sys
from pathlib import Path

def summarize(p):
    rates=json.loads((p/'whole-frame-rates.json').read_text())
    scopes=json.loads((p/'whole-scope-analysis.json').read_text())['flight']
    d=json.loads((p/'whole-analysis.json').read_text())
    stages={}
    for key in d['phases']['1']['segments']:
        stages[key]={}
        for typ in ['wall','renderThreadCpu','gpuElapsed']:
            values=[d['phases'][str(i)]['segments'][key][typ] for i in range(1,9)]
            n=sum(v['n'] for v in values)
            stages[key][typ]=sum(v.get('meanMs',0)*v['n'] for v in values)/n if n else None
    ticks=[r for r in csv.DictReader((p/'ticks.csv').open()) if r['phase'] not in ('approach','landing')]
    ms=[(int(r['endNano'])-int(r['startNano']))/1e6 for r in ticks]
    elapsed=(int(ticks[-1]['endNano'])-int(ticks[0]['startNano']))/1e9
    settings=json.loads((p/'settings.json').read_text())
    summary=(p/'whole-summary.txt').read_text()
    gpu={m[0]:{'meanMs':float(m[1]),'samples':int(m[2])} for m in re.findall(r'(?:; |timing on; )([^;]+?) cpu avg [^;]+? gpu last [^ ]+ avg ([0-9.]+) max [^ ]+ ms \((\d+)\)',summary)}
    out=dict(run=str(p),settings=settings,session=(p/'session.txt').read_text(),flight=rates['flight'],perPhase=rates,stages=stages,scopes={k:v['wall'] for k,v in scopes.items()},gpuAllSession=gpu,
      server=dict(measuredTicks=len(ticks),durationSeconds=elapsed,effectiveTps=len(ticks)/elapsed,meanMs=statistics.mean(ms),maxMs=max(ms),over50=sum(v>50 for v in ms)),
      probeSummary=summary.splitlines()[0],ifFastUpload=json.loads((p/'game/config/immediatelyfast.json').read_text())['fast_buffer_upload'])
    rows={}
    for x in csv.DictReader((p/'whole-frame.csv').open()):
        q=rows.setdefault(int(x['row']),{'phase':int(x['phase'])});q[x['marker']]=int(x['nano'])
    utc=int(re.search(r'utcMillis=(\d+)',summary)[1]);mono=int(re.search(r' nano=(\d+)',summary)[1]);slow=[];intervals=[]
    for i,q in rows.items():
        n=rows.get(i+1,{})
        if q['phase'] not in range(1,9) or q['phase']!=n.get('phase') or 'runBegin' not in q or 'runBegin' not in n or 'runEnd' not in q:continue
        ms=(n['runBegin']-q['runBegin'])/1e6
        intervals.append(ms)
        if ms<=50:continue
        seg={k:(q[b]-q[a])/1e6 for k,a,b in [('pre','runBegin','gameBegin'),('render','gameBegin','gameEnd'),('post','gameEnd','runEnd'),('terrain','sky','solid'),('limit','limitBegin','limitEnd')] if a in q and b in q}
        slow.append(dict(row=i,phase=q['phase'],ms=ms,segments=seg,utcBegin=utc+(q['runBegin']-mono)//1000000,utcEnd=utc+(n['runBegin']-mono)//1000000))
    assert len(intervals)==out['flight']['frames']
    ordered=sorted(intervals)
    out['flight']['p99Ms']=ordered[math.ceil(len(ordered)*.99)-1]
    out['flight']['over33_333']=sum(v>1000/30 for v in ordered)
    slow.sort(key=lambda x:-x['ms'])
    (p/'slow-segments.json').write_text(json.dumps(slow,indent=2))
    (p/'slow-windows.csv').write_text('\n'.join(str(x['row'])+','+str(x['utcBegin'])+','+str(x['utcEnd']) for x in slow))
    out['slowFrames']=slow
    (p/'retest-summary.json').write_text(json.dumps(out,indent=2))
    return out

if __name__=='__main__':
    out=[summarize(Path(x)) for x in sys.argv[1:]]
    print(json.dumps([{k:r[k] for k in ('run','flight','server','ifFastUpload','gpuAllSession')} for r in out],indent=2))
