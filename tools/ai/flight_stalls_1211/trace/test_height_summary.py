"""Small boundary fixtures for offline provenance summary only."""
from pathlib import Path
import csv,tempfile
from summarize_height import summarize

ORIGIN='bucketStart,source,requests,horizontalLengthMilliBlocks,returnedAccepted,enqueueVisits,newJobs,existingOrPending,rejected,failedRequests'.split(',')
JOB='source,enqueueTick,startTick,endTick,startNs,endNs,cpuNs,allocatedBytes,queueNs,outcome'.split(',')
checks=0
def check(value,label):
    global checks
    checks+=1
    assert value,label
def main():
    with tempfile.TemporaryDirectory(prefix='height-summary-fixture-') as td:
        p=Path(td);(p/'process-exit.json').write_text('{}')
        requests=[[300,'campaign_main_query',2,40000,1,3,1,1,1,0],[320,'campaign_explicit',1,10000,1,1,1,0,0,0]]
        jobs=[['campaign_main_query',280,300,319,100,200,50,1000,20,1],['campaign_main_query',300,319,320,200,400,60,2000,10,1],['campaign_main_query',300,299,301,50,100,20,500,10,1]]
        health={k:0 for k in ('tagDrops','rowDrops','missingTags','invalidLengths','openRequestsAtFinish','openOffersAtFinish','activeAtFinish','unfinishedOrCancelledTags')}
        def write():
            for name,header,rows in [('height-origins.csv',ORIGIN,requests),('height-jobs.csv',JOB,jobs)]:
                with (p/name).open('w',newline='') as f:w=csv.writer(f);w.writerow(header);w.writerows(rows)
            (p/'height-health.txt').write_text(''.join(f'{k}={v}\n' for k,v in {**health,'requestRows':len(requests),'completedRows':len(jobs),'maxWindowTickExclusive':5100}.items()))
        def rejects(label):
            try:summarize(p,300,320)
            except (AssertionError,ValueError,KeyError):check(True,label)
            else:check(False,label)
        write();r=summarize(p,300,320);s=r['sources']['campaign_main_query']
        check(s['requests']==2 and s['meanRequestedHorizontalBlocks']==20,'whole bucket exact sum')
        check(s['completedJobs']==1 and abs(s['workerWallS']-1e-7)<1e-15,'exclude crossing interval ends and prewindow starts')
        check(s['workerCpuS']==5e-8 and s['allocatedGB']==1e-6,'CPU and bytes independent scales')
        check(r['sources']['campaign_explicit']['requests']==0,'next bucket excluded')
        check(summarize(p,301,320)['sources']['campaign_main_query']['requests']==0,'partial bucket excluded')
        jobs[0][6]=-1;write();check(summarize(p,300,320)['sources']['campaign_main_query']['workerCpuS'] is None,'unsupported CPU not zero')
        jobs[0][6]=50;health['tagDrops']=1;write();check(summarize(p,300,320)['attributionIncomplete'],'dropped tags disclosed')
        health['tagDrops']=0;health['openOffersAtFinish']=1;write();check(summarize(p,300,320)['finishIncomplete'],'unfinished cutoff disclosed separately')
        health['openOffersAtFinish']=0;write()
        lines=(p/'height-origins.csv').read_text().splitlines();(p/'height-origins.csv').write_text('\n'.join(lines[:-1])+'\n');rejects('truncated origins rejected')
        requests.append(requests[0].copy());write();rejects('duplicate bucket/source rejected');requests.pop()
        requests[0][1]='unknown';write();rejects('unknown source rejected');requests[0][1]='campaign_main_query'
        write();lines=(p/'height-jobs.csv').read_text().splitlines();(p/'height-jobs.csv').write_text('\n'.join(lines[:-1])+'\n');rejects('truncated jobs rejected')
        write()
        try:summarize(p,5080,5120)
        except AssertionError:check(True,'overflow bucket rejected')
        else:check(False,'overflow bucket rejected')
    print('PASS height summary boundary fixtures checks='+str(checks))
if __name__=='__main__':main()
