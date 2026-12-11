"""Offline cumulative-counter comparison. Residual includes untracked/short-lived threads."""
from pathlib import Path
import csv,json,sys

def summarize(path,lo,hi):
    p=Path(path)
    assert (p/'process-exit.json').is_file(),'Wait for measured client exit'
    with (p/'trace-stages.csv').open(encoding='utf-8') as f:
        roots=[r for r in csv.DictReader(f) if r['stage']=='1' and int(r['flightStart'])>=lo and int(r['flightEnd'])<=hi]
    assert roots,'No server roots in selected interval'
    begin=min(int(r['startNs']) for r in roots);end=max(int(r['endNs']) for r in roots)
    with (p/'trace-system.csv').open(encoding='utf-8') as f:
        samples=[r for r in csv.DictReader(f) if begin<=int(r['ns'])<=end]
    assert len(samples)>=2,'Need two completed snapshots'
    first=min(samples,key=lambda r:int(r['ns']));last=max(samples,key=lambda r:int(r['ns']))
    a,b=int(first['ns']),int(last['ns']);elapsed=(b-a)/1e9
    assert elapsed>0,'Need distinct snapshot timestamps'
    snapshots={a:{},b:{}}
    with (p/'trace-threads.csv').open(encoding='utf-8') as f:
        for r in csv.DictReader(f):
            ns=int(r['ns'])
            if ns in snapshots:snapshots[ns][r['thread']]=r
    old,new=snapshots[a],snapshots[b];rows=[];unavailable=[]
    assert old and new,'Missing endpoint thread snapshot'
    for tid in old.keys()&new.keys():
        x,y=old[tid],new[tid];c0,c1=int(x['cpuNs']),int(y['cpuNs'])
        if c0<0 or c1<c0:unavailable.append(tid);continue
        b0,b1=int(x['allocatedBytes']),int(y['allocatedBytes'])
        rows.append(dict(thread=tid,name=y['name'],cpuS=(c1-c0)/1e9,cpuCores=(c1-c0)/1e9/elapsed,
                         allocatedMB=(b1-b0)/1e6 if b0>=0 and b1>=b0 else None))
    c0,c1=int(first['processCpuNs']),int(last['processCpuNs']);process=(c1-c0)/1e9 if c0>=0 and c1>=c0 else None
    tracked=sum(r['cpuS'] for r in rows)
    return dict(window=[lo,hi],snapshotNs=[a,b],elapsedS=elapsed,processCpuS=process,trackedJavaCpuS=tracked,
                unattributedCpuS=process-tracked if process is not None else None,
                residualMeaning='Includes VM/native activity, new/exited/unavailable Java threads and small snapshot timing differences; not pure GC or compiler CPU.',
                newThreads=sorted(new.keys()-old.keys()),exitedThreads=sorted(old.keys()-new.keys()),unavailableThreads=unavailable,
                threads=sorted(rows,key=lambda r:r['cpuS'],reverse=True))

if __name__=='__main__':
    p=Path(sys.argv[1]);lo=int(sys.argv[2]);hi=int(sys.argv[3]);out=summarize(p,lo,hi)
    (p/f'thread-window-{lo}-{hi}.json').write_text(json.dumps(out,indent=2),encoding='utf-8')
    print(json.dumps({k:v for k,v in out.items() if k!='threads'},indent=2))
    for row in out['threads'][:16]:print(json.dumps(row,ensure_ascii=False))
