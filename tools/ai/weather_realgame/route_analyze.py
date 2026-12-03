"""CHUNK-R1 paired scoring. Every measured frame is retained, including safepoints."""
import csv, json, math, re, statistics, sys
from datetime import datetime
from pathlib import Path

LIMIT = 33.3
PHASES = ('down1','low1','up1','high1','down2','low2','up2','high2')

def quantile(a, p):
    a=sorted(a); x=(len(a)-1)*p; i=int(x)
    return a[i] if i+1==len(a) else a[i]+(a[i+1]-a[i])*(x-i)

def stat(rows, pauses):
    a=[float(r['frameMs']) for r in rows]
    if not a:return None
    tail=sorted(a,reverse=True)[:max(1,math.ceil(len(a)*.01))]
    overlap=0
    for r in rows:
        if float(r['frameMs'])<=LIMIT:continue
        end=int(r['nano']); start=end-round(float(r['frameMs'])*1e6)
        if any(start<b and end>a for a,b in pauses):overlap+=1
    return dict(n=len(a),p50Ms=statistics.median(a),p99Ms=quantile(a,.99),fps1pctLow=1000/statistics.mean(tail),
                slow33=sum(x>LIMIT for x in a),excess33Ms=sum(max(0,x-LIMIT) for x in a),
                over50=sum(x>50 for x in a),maxMs=max(a),slow33OverlappingSafepointGt3=overlap)

def server_stat(rows):
    gaps=[(int(b['startNano'])-int(a['startNano']))/1e6 for a,b in zip(rows,rows[1:]) if int(b['worldTick'])==int(a['worldTick'])+1]
    work=[(int(r['endNano'])-int(r['startNano']))/1e6 for r in rows]
    return dict(tps=min(20,1000/statistics.mean(gaps)),msptMean=statistics.mean(work),msptP99=quantile(work,.99))

def read(run, formal=False):
    p=Path(run)
    settings=json.loads((p/'settings.json').read_text())
    session=dict(line.split('=',1) for line in (p/'session.txt').read_text().splitlines())
    assert session['result']=='END',session
    if formal:
        assert settings['chunkPhotos']=='false' and settings['entityWitness']=='false'
        assert settings['groundCase']=='false'
        assert settings['cloudDisabled']=='false' and settings['cloudPhotos']=='false'
        assert not settings['transitionDiagnostics'] and not settings['sparkBackgroundProfiler']
        assert settings['diagnostics']=='none' and settings['jfr']=='off'
        cloud=(p/'cloud-state.txt').read_text()
        assert 'active=true' in cloud and 'glError=0' in cloud,cloud
    frames=list(csv.DictReader((p/'frames.csv').open()))[1:]
    ticks=list(csv.DictReader((p/'ticks.csv').open()))
    client=list(csv.DictReader((p/'chunk-client.csv').open()))
    pauses=[]
    offset=int(session['monoNanos'])-int(session['epochMillis'])*1_000_000
    for line in (p/'game/bench-safepoint.log').read_text().splitlines():
        m=re.search(r'^\[([^]]+)\].*Total: (\d+) ns',line)
        if m and int(m[2])>3_000_000:
            end=round(datetime.fromisoformat(m[1].replace('Z','+00:00')).timestamp()*1e9)+offset
            pauses.append((end-int(m[2]),end))
    selected=[r for r in frames if r['phase'] in PHASES]
    measured=[r for r in ticks if r['phase'] in PHASES]
    assert len(selected)>1000 and all(r['thirdPersonMounted']=='1' for r in selected)
    phases={ph:stat([r for r in selected if r['phase']==ph],pauses) for ph in PHASES}
    heights={ph:[min(float(r['y']) for r in ticks if r['phase']==ph),max(float(r['y']) for r in ticks if r['phase']==ph)] for ph in PHASES}
    warmup=[r for r in ticks if r['phase']=='approach']
    qualification={
        'bothLowBelow450':all(heights[ph][1]<450 for ph in ('low1','low2')),
        'bothHighAbove1000':all(heights[ph][0]>1000 for ph in ('high1','high2')),
        'freshFastApproach':int(session['approachFreshFastTicks'])>=10,
        'warmupSeconds':(int(warmup[-1]['endNano'])-int(warmup[0]['startNano']))/1e9,
        'view13far64':settings['viewDistance']==13 and settings['distant']==64,
        'resolution2560x1600':settings['renderWidth']==2560 and settings['renderHeight']==1600,
    }
    if formal:
        assert all(v for k,v in qualification.items() if k!='warmupSeconds'),qualification
        assert 55<=qualification['warmupSeconds']<=70,qualification
    lowClient=[r for r in client if r['phase'] in ('low1','low2')]
    arrivals=[]
    for ph in ('low1','low2'):
        sub=[r for r in client if r['phase']==ph]
        origin=int(sub[0]['nano']); bins={}
        for before,r in zip(client,client[1:]):
            if r['phase']!=ph:continue
            second=(int(r['nano'])-origin)//1_000_000_000
            bins[second]=bins.get(second,0)+int(r['arrivals'])-int(before['arrivals'])
        seconds=(int(sub[-1]['nano'])-int(sub[0]['nano']))/1e9
        arrivals.append({'phase':ph,'perSecond':bins,'seconds':seconds,'meanPerSecond':sum(bins.values())/seconds})
    stop=next((int(r['nano']) for r in client if r['phase']=='landing' and r['stopped']=='1'),None)
    restored=next((int(r['nano']) for r in client if stop and int(r['nano'])>=stop and r['full13Missing']=='0'),None)
    touchdownIndex=next((i for i,r in enumerate(client) if r['phase']=='landing' and r['touchdown']=='1'),None)
    touchdown=client[touchdownIndex] if touchdownIndex is not None else None
    beforeTouchdown=client[touchdownIndex-1] if touchdownIndex is not None and touchdownIndex>0 else None
    landingFrames=[r for r in frames if stop and int(r['nano'])>=stop and (restored is None or int(r['nano'])<=restored)]
    clusters=sum(float(a['frameMs'])>50 and float(b['frameMs'])>50 for a,b in zip(landingFrames,landingFrames[1:]))
    return dict(run=str(p),settings=settings,qualified=qualification,heights=heights,overall=stat(selected,pauses),
        low=stat([r for r in selected if r['phase'] in ('low1','low2')],pauses),phases=phases,
        server=server_stat(measured),lowServer=server_stat([r for r in measured if r['phase'] in ('low1','low2')]),
        clockOffsetChangeMs=(int(session['endMonoNanos'])-int(session['endEpochMillis'])*1_000_000-offset)/1e6,
        lowArrivals=arrivals,frontMissingMean=statistics.mean(int(r['frontMissing3']) for r in lowClient),
        frontMissingSum=sum(int(r['frontMissing3']) for r in lowClient),frontSamples=len(lowClient),
        landing=dict(stopped=stop is not None,restored13Seconds=(restored-stop)/1e9 if restored else None,
                     consecutiveGt50Pairs=clusters,touchdownMissing3=int(touchdown['landingMissing3']) if touchdown else None,
                     beforeTouchdownMissing3=int(beforeTouchdown['landingMissing3']) if beforeTouchdown else None,
                     border14PaddingMissingAtEnd=next((int(r['border14PaddingMissing']) for r in reversed(client) if 'border14PaddingMissing' in r and int(r['border14PaddingMissing'])>=0),None)))

if __name__=='__main__':
    results=[read(p) for p in sys.argv[1:]]
    out=Path(__file__).with_name('comparison.json');out.write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf8')
    for r in results:print(Path(r['run']).name,'low',round(r['low']['fps1pctLow'],3),'p99',round(r['low']['p99Ms'],3),'frontMissing',round(r['frontMissingMean'],3),'qualification',r['qualified'],'landing',r['landing'])
