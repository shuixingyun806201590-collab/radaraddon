"""Small independent CSV fixtures; no Java, game process, or real trace reads."""
import copy,csv,hashlib,json,tempfile,zipfile
from pathlib import Path
from summarize_trace import batch_issues,summarize
checks=0
def check(value,why):
    global checks
    checks+=1
    assert value,why
def batch(tid=1,seq=0,start=1000,flight=400):
    base=dict(thread=tid,sequence=seq,flightStart=flight,flightEnd=flight,startNs=start,endNs=start+100,hookProbeNs=7,partial=False,dropped=0,errors=0,calls=1,aborted=0,abortedInclusiveWallNs=0,abortedInclusiveCpuNs=0,abortedInclusiveBytes=0)
    return [dict(base,stage=0,inclusiveWallNs=100,exclusiveWallNs=60,inclusiveCpuNs=80,exclusiveCpuNs=50,inclusiveBytes=1000,exclusiveBytes=600,maxWallNs=100),dict(base,stage=2,inclusiveWallNs=40,exclusiveWallNs=40,inclusiveCpuNs=30,exclusiveCpuNs=30,inclusiveBytes=400,exclusiveBytes=400,maxWallNs=40)]
def fixture(p,rows,summary_extra='',finish='writerAlive=false\nqueueRemaining=0\nfailures=0\n'):
    (p/'game/mods').mkdir(parents=True,exist_ok=True)
    jar=p/'game/mods/hse-bench-probe.jar'
    with zipfile.ZipFile(jar,'w') as z:z.writestr('trace-targets.json',json.dumps([dict(id=i,target='test',method='stage'+str(i),descriptor='()V',root=i in (0,1,42)) for i in [0,1,2,3,42]]))
    (p/'settings.json').write_text(json.dumps({'probe':hashlib.sha256(jar.read_bytes()).hexdigest()}))
    (p/'process-exit.json').write_text('{}');(p/'session.txt').write_text('fixture')
    with (p/'trace-stages.csv').open('w',newline='') as f:
        w=csv.DictWriter(f,fieldnames=list(batch()[0]));w.writeheader()
        for r in rows:w.writerow({k:str(v).lower() if isinstance(v,bool) else v for k,v in r.items()})
    (p/'trace-summary.txt').write_text('failures=0\nqueueRemaining=0\nrows='+str(len(rows))+'\n'+summary_extra)
    (p/'trace-finish.txt').write_text(finish)
def main():
    original=batch();check(not batch_issues(original,0),'valid batch')
    for name,change in [('duplicate-stage',lambda r:r.append(copy.deepcopy(r[1]))),('inconsistent-metadata',lambda r:r[1].update(hookProbeNs=8)),('root-count',lambda r:r[0].update(calls=2)),('partial-or-aborted',lambda r:r[1].update(partial=True)),('nonconserving-WallNs',lambda r:r[1].update(exclusiveWallNs=39)),('nonconserving-CpuNs',lambda r:r[1].update(exclusiveCpuNs=29)),('nonconserving-Bytes',lambda r:r[1].update(exclusiveBytes=399))]:
        rows=copy.deepcopy(original);change(rows);check(name in batch_issues(rows,0),name)
    rows=copy.deepcopy(original)
    for r in rows:r.update(inclusiveCpuNs=-1,exclusiveCpuNs=-1,inclusiveBytes=-1,exclusiveBytes=-1)
    check(not batch_issues(rows,0),'unavailable metrics not invented')
    with tempfile.TemporaryDirectory(prefix='trace-summary-review-') as td:
        p=Path(td)
        rows=batch()+batch(2,0,1050)+batch(1,1,1200)+batch(2,1,1250)
        bad=batch(1,2,1400);bad[1]['exclusiveWallNs']=1
        boundary=batch(1,3,1600,299)
        for r in boundary:r['flightEnd']=301
        fixture(p,rows+bad+boundary)
        result=summarize(p);frames=result['renderFrames']
        check(frames['completeBatches']==4 and frames['partialOrInvalid']==1,'reject corrupt batch before aggregates')
        check(frames['exclusiveResidualMaxAbsNs']==0,'accepted conservation')
        check(frames['hookProbeMeanMs']==7/1e6,'metadata once per batch not per stage')
        check(frames['rootGapMeanMs']==100/1e6,'thread-interleaved gaps kept separately')
        check(frames['boundaryExcluded']==1 and frames['longestBoundaryMs']==100/1e6,'boundary-crossing span exposed')
        check(frames['stages'][0]['exclusiveWallNs']==240,'bad batch excluded from totals')
        check(result['analysisIncomplete'],'rejected batch makes analysis incomplete')
        first=batch(1,0,1000);middle=batch(1,1,1120);last=batch(1,2,1250)
        middle[0]['stage']=42
        fixture(p,first+middle+last)
        result=summarize(p);frames=result['renderFrames']
        check(result['additionalRootKeys']==['root42'] and result['root42']['completeBatches']==1,'manifest declares additional root')
        check(frames['sequenceGaps']==0 and frames['interveningKnownBatches']==1 and frames['rootGapMeanMs']==150/1e6,'known intervening wait root is not a lost batch')
        check(not result['analysisIncomplete'],'complete multi-root recording')
        fixture(p,first+last)
        result=summarize(p);check(result['renderFrames']['sequenceGaps']==1 and result['renderFrames']['rootGapMeanMs'] is None,'truly missing sequence excluded from gap average');check(result['analysisIncomplete'],'true missing sequence makes analysis incomplete')
        fixture(p,first+last)
        summary=(p/'trace-summary.txt').read_text().replace('rows=4','rows=6');(p/'trace-summary.txt').write_text(summary)
        result=summarize(p);check(result['declaredRows']==6 and result['csvRows']==4 and result['analysisIncomplete'],'whole-batch truncation detected by declared rows')
        fixture(p,batch()+batch(1,1,1090))
        result=summarize(p);check(result['renderFrames']['negativeRootGaps']==1 and result['analysisIncomplete'],'overlapping root intervals flagged incomplete')
        fixture(p,rows,summary_extra='thread=99 name=never-written open=0 suppressed=0 unflushedWindowStart=0 publishNs=8 dropped=7 errors=2\n')
        result=summarize(p);check(result['maxCumulativeDropsByThread']['99']==7 and result['maxCumulativeErrorsByThread']['99']==2,'final unseen-thread losses retained');check(result['recordingIncomplete'],'tail losses make recording incomplete')
        fixture(p,rows,summary_extra='thread=1 name=short open=0 suppressed=0 unflushedWindowStart=12 publishNs=8 dropped=0 errors=0\n')
        check(summarize(p)['recordingIncomplete'],'short unflushed window visible')
        for finish in ['writerAlive=true\nqueueRemaining=0\nfailures=0\n','writerAlive=false\nqueueRemaining=3\nfailures=0\n','writerAlive=false\nqueueRemaining=0\nfailures=1\n']:
            fixture(p,rows,finish=finish);check(summarize(p)['recordingIncomplete'],'finish health gates completeness')
        fixture(p,rows);(p/'settings.json').write_text(json.dumps({'probe':'wrong'}))
        try:summarize(p);raise AssertionError('hash mismatch accepted')
        except AssertionError as e:check('hash mismatch' in str(e).lower(),'manifest bound to recorded probe')
        fixture(p,rows);(p/'process-exit.json').unlink()
        try:summarize(p);raise AssertionError('live run accepted')
        except AssertionError as e:check('running' in str(e),'running game excluded')
    print('PASS',checks,'independent parser fixtures; no Java/game/real capture read')
if __name__=='__main__':main()
