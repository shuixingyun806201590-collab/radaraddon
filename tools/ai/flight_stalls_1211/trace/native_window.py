"""Offline native CPU attribution with UTC-aligned whole snapshots and explicit residuals."""
from pathlib import Path
from datetime import datetime
from collections import defaultdict
import csv,hashlib,json,re,sys

def group(name):
    if re.fullmatch(r'C[12] CompilerThread\d+',name):return 'jit_compiler'
    if re.fullmatch(r'GC Thread#\d+|G1 Conc#\d+|G1 Refine#\d+|G1 Main Marker|G1 Service',name):return 'g1_gc'
    if name in ('VM Thread','VM Periodic Task Thread'):return 'vm_control'
    return 'other_named' if name else 'unnamed'

def summarize(path,lo,hi):
    p=Path(path);assert (p/'process-exit.json').is_file(),'Wait for measured client exit'
    receipt=json.loads((p/'native-exit.json').read_text());assert receipt['exit']==0 and receipt['forced'] is False,'Collector exit not clean'
    settings=json.loads((p/'settings.json').read_text());assert settings['nativeCpuTelemetry'] is True
    assert hashlib.sha256((p/'native-collector.py').read_bytes()).hexdigest()==settings['nativeCollectorSha256'],'Collector artifact mismatch'
    health=json.loads((p/'native-health.json').read_text());assert health['error'] is None and health['reason']=='target_exited','Collector did not finish normally'
    flight=(p/'flight.txt').read_text();m=re.search(r'FLIGHT_BEGIN epoch=(\S+) ns=(\d+)',flight);assert m
    # datetime rounds Java's nanosecond UTC string to microseconds; retain its fractional digits explicitly.
    stamp=m[1];base,fraction=stamp.rstrip('Z').split('.') if '.' in stamp else (stamp.rstrip('Z'),'')
    epoch=int(datetime.fromisoformat(base+'+00:00').timestamp())*10**9+int((fraction+'0'*9)[:9]);origin=int(m[2])
    with (p/'ticks.csv').open() as f:ticks=[r for r in csv.DictReader(f) if lo<=int(r['flightTick'])<=hi]
    assert ticks and int(ticks[0]['flightTick'])==lo and int(ticks[-1]['flightTick'])==hi,'Incomplete requested tick window'
    start=epoch+int(ticks[0]['endNs'])-int(ticks[0]['tickNs'])-origin;end=epoch+int(ticks[-1]['endNs'])-origin
    with (p/'native-system.csv').open() as f:all_samples=[{k:int(v) for k,v in r.items()} for r in csv.DictReader(f)]
    assert len(all_samples)==health['samples'],'System row mismatch'
    assert [r['sample'] for r in all_samples]==list(range(len(all_samples))),'Sample sequence mismatch'
    for s in all_samples:
        assert 0<=s['failed']<=s['enumerated'],'Invalid snapshot counts'
        assert s['utcEndNs']>=s['utcStartNs'] and s['perfEndNs']>=s['perfStartNs'],'Negative snapshot duration'
        assert abs((s['utcEndNs']-s['utcStartNs'])-(s['perfEndNs']-s['perfStartNs']))<5_000_000,'Snapshot UTC/QPC drift >5ms'
        first=all_samples[0]
        assert abs((s['utcStartNs']-first['utcStartNs'])-(s['perfStartNs']-first['perfStartNs']))<5_000_000,'Cumulative UTC/QPC drift >5ms'
    for a,b in zip(all_samples,all_samples[1:]):
        assert b['utcStartNs']>a['utcStartNs'] and b['perfStartNs']>a['perfStartNs'],'Non-monotonic clock'
        assert abs((b['utcStartNs']-a['utcStartNs'])-(b['perfStartNs']-a['perfStartNs']))<5_000_000,'UTC/QPC drift >5ms'
        assert a['processCreated100ns']==b['processCreated100ns'],'Process identity changed'
    samples=[s for s in all_samples if start<=s['utcStartNs']<=s['utcEndNs']<=end]
    assert len(samples)>=2,'Need two whole snapshots'
    a,b=samples[0],samples[-1];snapshots={};count=0;declared={s['sample'] for s in all_samples}
    with (p/'native-threads.csv').open(encoding='utf-8') as f:
        for r in csv.DictReader(f):
            count+=1;sample=int(r['sample']);key=(int(r['tid']),int(r['created100ns']))
            assert sample in declared,'Undeclared thread sample'
            assert key[0]>0 and key[1]>0,'Invalid native thread identity'
            assert min(int(r[k]) for k in ('cpuNs','kernelNs','userNs'))>=0,'Invalid CPU counter'
            assert int(r['cpuNs'])==int(r['kernelNs'])+int(r['userNs']),'Inconsistent CPU counters'
            rows=snapshots.setdefault(sample,{})
            assert all(k[0]!=key[0] for k in rows),'Duplicate native thread ID';rows[key]=r
    assert count==health['rows'],'Thread row mismatch'
    for s in all_samples:
        data=snapshots.get(s['sample'],{})
        assert len(data)+s['failed']==s['enumerated'],'Snapshot count mismatch'
        assert sum(not r['name'] for r in data.values())==s['unnamed'],'Unnamed count mismatch'
        assert sum(int(r['nameStatus'])<0 for r in data.values())==s['nameFailed'],'Name failure count mismatch'
    assert sum(s['failed'] for s in all_samples)==health['threadReadFailures'],'Read failure count mismatch'
    assert sum(s['unnamed'] for s in all_samples)==health['unnamedRows'],'Unnamed total mismatch'
    assert sum(s['nameFailed'] for s in all_samples)==health['nameFailures'],'Name failure total mismatch'
    old,new=snapshots[a['sample']],snapshots[b['sample']];rows=[];unavailable=[]
    for key in old.keys()&new.keys():
        x,y=old[key],new[key];cpu=int(y['cpuNs'])-int(x['cpuNs'])
        if cpu<0:unavailable.append(key);continue
        kind=group(y['name']) if x['name']==y['name'] and int(x['nameStatus'])>=0 and int(y['nameStatus'])>=0 else 'renamed_or_unavailable'
        rows.append(dict(tid=key[0],created100ns=key[1],name=y['name'],group=kind,cpuS=cpu/1e9))
    groups=defaultdict(float)
    for r in rows:groups[r['group']]+=r['cpuS']
    process=(b['processCpuNs']-a['processCpuNs'])/1e9;assert process>=0,'Process counter went backwards'
    tracked=sum(r['cpuS'] for r in rows)
    return dict(window=[lo,hi],utcBoundsNs=[start,end],snapshotUtcNs=[a['utcStartNs'],b['utcStartNs']],
                elapsedS=(b['perfStartNs']-a['perfStartNs'])/1e9,processCpuS=process,trackedNativeCpuS=tracked,
                residualCpuS=process-tracked,groups=dict(groups),newThreads=sorted(new.keys()-old.keys()),exitedThreads=sorted(old.keys()-new.keys()),
                unavailableThreads=unavailable,windowReadFailures=sum(s['failed'] for s in samples),windowNameFailures=sum(s['nameFailed'] for s in samples),
                maxSnapshotWallMs=max((s['perfEndNs']-s['perfStartNs'])/1e6 for s in samples),
                threads=sorted(rows,key=lambda r:r['cpuS'],reverse=True),health=health,
                limitations='Observed native thread names identify groups. Only surviving identities at both snapshots contribute. Residual includes short-lived/new/exited/unreadable threads and non-atomic read timing; not all residual is VM CPU. Do not add these totals to overlapping Java counters.')

if __name__=='__main__':
    p=Path(sys.argv[1]);lo=int(sys.argv[2]);hi=int(sys.argv[3]);a=summarize(p,lo,hi)
    (p/f'native-window-{lo}-{hi}.json').write_text(json.dumps(a,indent=2),encoding='utf-8')
    print(json.dumps({k:v for k,v in a.items() if k not in ('threads','health')},indent=2))
    for r in a['threads'][:18]:print(json.dumps(r))
