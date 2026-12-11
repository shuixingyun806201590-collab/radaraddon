"""Offline source attribution; completed-job windows are not enqueue cohorts."""
from pathlib import Path
import csv,json,sys

def summarize(path,lo,hi):
    p=Path(path)
    assert (p/'process-exit.json').is_file(),'Wait for measured client exit'
    assert 160<=lo<hi,'Choose a measured interval'
    health=dict(line.split('=',1) for line in (p/'height-health.txt').read_text().splitlines() if '=' in line)
    assert hi<=int(health['maxWindowTickExclusive']),'Window includes overflow bucket'
    with (p/'height-origins.csv').open() as f:
        requests=list(csv.DictReader(f))
    with (p/'height-jobs.csv').open() as f:
        jobs=list(csv.DictReader(f))
    assert len(jobs)==int(health['completedRows']),'Truncated job file'
    assert len(requests)==int(health['requestRows']),'Truncated request file'
    sources=('other_or_unscoped','campaign_explicit','campaign_main_query','other_query')
    assert all(r['source'] in sources for r in [*requests,*jobs]),'Unknown source'
    assert len({(r['bucketStart'],r['source']) for r in requests})==len(requests),'Duplicate request bucket/source'
    assert all(int(r['bucketStart'])>=0 and int(r['bucketStart'])%20==0 for r in requests),'Invalid request bucket'
    result={}
    for source in sources:
        # Buckets are [start,start+20); only whole buckets are additive here.
        rs=[r for r in requests if r['source']==source and lo<=int(r['bucketStart']) and int(r['bucketStart'])+20<=hi]
        js=[r for r in jobs if r['source']==source and lo<=int(r['startTick']) and int(r['endTick'])<hi]
        assert all(int(r['endNs'])>=int(r['startNs']) for r in js),'Invalid job time'
        count=sum(int(r['requests']) for r in rs)
        total=lambda field:sum(int(r[field]) for r in rs)
        available=lambda field:sum(int(r[field]) for r in js)/1e9 if all(int(r[field])>=0 for r in js) else None
        result[source]=dict(requests=count,meanRequestedHorizontalBlocks=total('horizontalLengthMilliBlocks')/1000/count if count else None,
            returnedAccepted=total('returnedAccepted'),enqueueVisits=total('enqueueVisits'),newJobs=total('newJobs'),
            existingOrPending=total('existingOrPending'),rejected=total('rejected'),failedRequests=total('failedRequests'),
            completedJobs=len(js),workerWallS=sum(int(r['endNs'])-int(r['startNs']) for r in js)/1e9,
            workerCpuS=available('cpuNs'),allocatedGB=available('allocatedBytes'),
            failedJobs=sum(int(r['outcome'])!=1 for r in js),
            unpairedQueueTimes=sum(int(r['queueNs'])<0 for r in js),
            meanQueueMs=sum(int(r['queueNs']) for r in js if int(r['queueNs'])>=0)/max(1,sum(int(r['queueNs'])>=0 for r in js))/1e6)
        assert total('enqueueVisits')==total('newJobs')+total('existingOrPending')+total('rejected'),'Enqueue accounting mismatch'
    return dict(window=[lo,hi],requestWindow='whole 20-tick buckets within [lo,hi)',jobWindow='startTick>=lo and endTick<hi; costs attributed to first offer, not current request',
        health=health,attributionIncomplete=any(int(health[k]) for k in ('tagDrops','rowDrops','missingTags','invalidLengths')),
        finishIncomplete=any(int(health[k]) for k in ('unfinishedOrCancelledTags','activeAtFinish','openRequestsAtFinish','openOffersAtFinish')),
        sources=result,limitations='No causal FPS/TPS effect inferred. NewJobs counts admissions; completions may belong to admissions outside this interval. Worker wall times overlap across threads.')

if __name__=='__main__':
    p=Path(sys.argv[1]);lo=int(sys.argv[2]);hi=int(sys.argv[3]);out=summarize(p,lo,hi)
    (p/f'height-analysis-{lo}-{hi}.json').write_text(json.dumps(out,indent=2),encoding='utf-8')
    print(json.dumps(out,indent=2))
