"""Offline diagnostic accounting. Reject partial batches for additive attribution; expose coverage gaps."""
from pathlib import Path
import csv,hashlib,json,re,statistics,sys,zipfile
from collections import defaultdict

def batch_issues(rows,root):
    issues=[];ids=[r['stage'] for r in rows]
    if len(set(ids))!=len(ids):issues.append('duplicate-stage')
    meta=('thread','sequence','flightStart','flightEnd','startNs','endNs','hookProbeNs','partial','dropped','errors')
    if any(any(r[k]!=rows[0][k] for k in meta) for r in rows):issues.append('inconsistent-metadata')
    roots=[r for r in rows if r['stage']==root]
    if len(roots)!=1 or roots[0]['calls']!=1:issues.append('root-count')
    if any(r['partial'] or r['aborted'] or r['exclusiveWallNs']<0 for r in rows):issues.append('partial-or-aborted')
    if len(roots)==1:
        for prefix in ('WallNs','CpuNs','Bytes'):
            whole=roots[0]['inclusive'+prefix];parts=[r['exclusive'+prefix] for r in rows]
            if whole>=0 and all(v>=0 for v in parts) and whole!=sum(parts):issues.append('nonconserving-'+prefix)
    return issues

def summarize(path,lo=300,hi=1000):
    p=Path(path)
    assert (p/'process-exit.json').is_file(),'Do not analyze while the measured client is running'
    probe=p/'game/mods/hse-bench-probe.jar';settings=json.loads((p/'settings.json').read_text(encoding='utf-8'))
    assert hashlib.sha256(probe.read_bytes()).hexdigest()==settings['probe'],'Recorded probe hash mismatch'
    with zipfile.ZipFile(probe) as z:targets=json.loads(z.read('trace-targets.json'))
    labels={r['id']:r['target']+'.'+r['method']+r['descriptor'] for r in targets}
    groups=defaultdict(list)
    with (p/'trace-stages.csv').open(encoding='utf-8') as f:
        for row in csv.DictReader(f):
            values={k:(v=='true' if k=='partial' else int(v)) for k,v in row.items()}
            groups[(values['thread'],values['sequence'])].append(values)
    chosen=[rs for rs in groups.values() if rs[0]['flightStart']>=lo and rs[0]['flightEnd']<=hi]
    output={'diagnosticOnly':True,'probeSha256':settings['probe'],'window':[lo,hi],'session':(p/'session.txt').read_text(encoding='utf-8'),
            'summary':(p/'trace-summary.txt').read_text(encoding='utf-8'),'finish':(p/'trace-finish.txt').read_text(encoding='utf-8'),
            'accounting':'Only exclusive time in complete same-thread root batches is additive. Probe metadata is deduplicated. GPU intervals and thread snapshots are not added to spans.'}
    root_specs=[(0,'renderFrames'),(1,'serverTicks')]+[(t['id'],'root'+str(t['id'])) for t in targets if t.get('root') and t['id'] not in (0,1)]
    for root,label in root_specs:
        batches=[rs for rs in chosen if any(r['stage']==root for r in rs)]
        good=[rs for rs in batches if not batch_issues(rs,root)]
        rejected=[{'thread':rs[0]['thread'],'sequence':rs[0]['sequence'],'issues':batch_issues(rs,root)} for rs in batches if batch_issues(rs,root)]
        boundary=[rs for rs in groups.values() if any(r['stage']==root for r in rs) and rs[0]['flightEnd']>=lo and rs[0]['flightStart']<=hi and not(rs[0]['flightStart']>=lo and rs[0]['flightEnd']<=hi)]
        roots=[next(r for r in rs if r['stage']==root) for rs in good]
        totals=defaultdict(lambda:defaultdict(int));worst=[];residuals=[]
        for rs,r in zip(good,roots):
            residuals.append(r['inclusiveWallNs']-sum(x['exclusiveWallNs'] for x in rs))
            for s in rs:
                for key in ('calls','inclusiveWallNs','exclusiveWallNs','inclusiveCpuNs','exclusiveCpuNs','inclusiveBytes','exclusiveBytes'):
                    if totals[s['stage']][key]<0 or s[key]<0:totals[s['stage']][key]=-1
                    else:totals[s['stage']][key]+=s[key]
            worst.append({'startNs':r['startNs'],'endNs':r['endNs'],'flight':r['flightEnd'],'wallMs':r['inclusiveWallNs']/1e6,
                          'cpuMs':r['inclusiveCpuNs']/1e6 if r['inclusiveCpuNs']>=0 else None,
                          'topExclusive':[(labels[s['stage']],s['exclusiveWallNs']/1e6) for s in sorted(rs,key=lambda x:x['exclusiveWallNs'],reverse=True)[:5]]})
        per_thread=defaultdict(list)
        for row in roots:per_thread[row['thread']].append(row)
        pairs=[]
        for items in per_thread.values():
            ordered=sorted(items,key=lambda r:r['startNs']);pairs.extend(zip(ordered,ordered[1:]))
        # Gaps include excluded intervals too: do not silently bridge missing sequences as normal frame spacing.
        def missing_between(a,b):return any((a['thread'],seq) not in groups for seq in range(a['sequence']+1,b['sequence']))
        gaps=[b['startNs']-a['endNs'] for a,b in pairs if not missing_between(a,b)]
        n=len(good)
        output[label]={'batches':len(batches),'completeBatches':n,'partialOrInvalid':len(batches)-n,
                       'rejectedBatches':rejected,'boundaryExcluded':len(boundary),
                       'longestBoundaryMs':max((r['inclusiveWallNs']/1e6 for rs in boundary for r in rs if r['stage']==root),default=0),
                       'sequenceGaps':sum(missing_between(a,b) for a,b in pairs),'negativeRootGaps':sum(g<0 for g in gaps),
                       'interveningKnownBatches':sum(b['sequence']-a['sequence']-1 for a,b in pairs if not missing_between(a,b)),
                       'rootWallMeanMs':statistics.mean(r['inclusiveWallNs'] for r in roots)/1e6 if roots else None,
                       'rootCpuMeanMs':statistics.mean(r['inclusiveCpuNs'] for r in roots)/1e6 if roots and all(r['inclusiveCpuNs']>=0 for r in roots) else None,
                       'exclusiveResidualMaxAbsNs':max(map(abs,residuals),default=0),
                       'rootGapMeanMs':statistics.mean(gaps)/1e6 if gaps else None,'rootGapMaxMs':max(gaps,default=0)/1e6,
                       'hookProbeMeanMs':statistics.mean(rs[0]['hookProbeNs'] for rs in good)/1e6 if good else None,
                       'stages':[dict(id=stage,label=labels[stage],**metrics,exclusiveMeanMs=metrics['exclusiveWallNs']/max(1,n)/1e6) for stage,metrics in sorted(totals.items(),key=lambda v:v[1]['exclusiveWallNs'],reverse=True)],
                       'worst':sorted(worst,key=lambda r:r['wallMs'],reverse=True)[:8]}
    output['observedStageIds']=sorted({r['stage'] for rs in chosen for r in rs})
    output['unobservedStageIds']=sorted(set(labels)-set(output['observedStageIds']))
    tids={t for t,_ in groups}
    output['maxCumulativeDropsByThread']={str(t):max(rs[0]['dropped'] for (tid,_),rs in groups.items() if tid==t) for t in tids}
    output['maxCumulativeErrorsByThread']={str(t):max(rs[0]['errors'] for (tid,_),rs in groups.items() if tid==t) for t in tids}
    final_threads=[]
    for line in output['summary'].splitlines():
        if line.startswith('thread='):
            values={k:int(v) for k,v in re.findall(r'(thread|open|suppressed|unflushedWindowStart|publishNs|dropped|errors)=(\d+)',line)}
            final_threads.append(values)
            for field,dest in [('dropped','maxCumulativeDropsByThread'),('errors','maxCumulativeErrorsByThread')]:
                tid=str(values['thread']);output[dest][tid]=max(output[dest].get(tid,0),values[field])
    output['finalThreadStates']=final_threads
    health={}
    for line in (output['summary']+'\n'+output['finish']).splitlines():
        if '=' in line and not line.startswith('thread='):
            key,value=line.split('=',1)
            if key in ('writerAlive','queueRemaining','failures'):health[key]=value
    output['recordingHealth']=health
    output['recordingIncomplete']=health.get('writerAlive')!='false' or health.get('queueRemaining')!='0' or health.get('failures')!='0' or any(output['maxCumulativeDropsByThread'].values()) or any(output['maxCumulativeErrorsByThread'].values()) or any(t['open'] or t['suppressed'] or t['unflushedWindowStart'] for t in final_threads)
    declared=re.search(r'^rows=(\d+)$',output['summary'],re.M)
    output['csvRows']=sum(len(rs) for rs in groups.values())
    output['declaredRows']=int(declared[1]) if declared else None
    output['analysisIncomplete']=output['declaredRows']!=output['csvRows'] or any(output[k]['partialOrInvalid'] or output[k]['negativeRootGaps'] or output[k]['sequenceGaps'] for _,k in root_specs)
    output['additionalRootKeys']=[k for _,k in root_specs if k not in ('renderFrames','serverTicks')]
    return output

if __name__=='__main__':
    path=Path(sys.argv[1]);out=summarize(path,int(sys.argv[2]) if len(sys.argv)>2 else 300,int(sys.argv[3]) if len(sys.argv)>3 else 1000)
    (path/'trace-analysis.json').write_text(json.dumps(out,ensure_ascii=False,indent=2),encoding='utf-8')
    for key in ['renderFrames','serverTicks',*out['additionalRootKeys']]:
        r=out[key];print(key,json.dumps({k:v for k,v in r.items() if k not in ('stages','worst','rejectedBatches')},ensure_ascii=False))
        for stage in r['stages'][:10]:print(' ',round(stage['exclusiveMeanMs'],3),'ms',stage['calls'],'calls',stage['label'])
    print('unobserved',out['unobservedStageIds'],'drops',out['maxCumulativeDropsByThread'],'errors',out['maxCumulativeErrorsByThread'])
