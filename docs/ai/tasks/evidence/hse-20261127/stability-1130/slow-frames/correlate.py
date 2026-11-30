"""Extract the five >100-ms frames and the longest consecutive disk slow streak."""
from pathlib import Path
import csv,datetime,sys,json,collections
D=Path(__file__).resolve().parent
W=D.parent.parent
sys.path.insert(0,str(W.parent/'client-timing-1130'))
import analyze
rows=list(csv.DictReader((D.parent/'慢帧明细.csv').open(encoding='utf-8-sig')))
rows=[r for r in rows if r['配置']=='R9 · 手动' and r['统计组']=='预定正式']
district=collections.defaultdict(list)
for r in rows:district[r['实飞编号']].append(r)
chron=[]
for run,rr in district.items():
    clusters=[]
    for r in rr:
        if clusters and int(r['帧起点CSV行'])==int(clusters[-1][-1]['帧起点CSV行'])+1:
            clusters[-1].append(r)
        else:clusters.append([r])
    for c in clusters:
        if len(c)==8 and c[0]['地形']=='磁盘已有':
            chron.append(c)
assert len(chron)==1
cl=chron[0]
selected=[r for r in rows if r['超过100毫秒']=='1' or r in cl]
assert sum(r['超过100毫秒']=='1' for r in selected)==5
groups=collections.defaultdict(list)
for r in selected:groups[r['实飞编号']].append(r)
def ftime(n):
    return datetime.datetime.fromtimestamp(n//1_000_000_000,datetime.timezone(datetime.timedelta(hours=8))).strftime('%H:%M:%S')+f'.{n%1_000_000_000//1_000_000:03}'
def epoch(v,ss):
    first,last=int(ss['monoNanos']),int(ss['endMonoNanos'])
    o0,o1=int(ss['epochMillis'])*1_000_000-first,int(ss['endEpochMillis'])*1_000_000-last
    return v+o0+round((o1-o0)*(v-first)/(last-first))
def num(x):return round(x/1e6,4)
def parse_span(rows,a,b):
    return [(max(a,x),min(b,y)) for x,y in rows if x<b and y>a]
def union(s):
    return analyze.union(s)
summ=[]
for run,rr in groups.items():
    source=W.parent/'transition-spark-r9-1130/runs'/run
    ss=dict(line.split('=',1) for line in (source/'session.txt').read_text().splitlines())
    spans=[(int(r['起点纳秒']),int(r['终点纳秒'])) for r in rr]
    epochs=[(epoch(a,ss),epoch(b,ss)) for a,b in spans]
    if '--prepare' in sys.argv:
        (D/(run+'.windows.tsv')).write_text(''.join(f'{a}\t{b}\n' for a,b in epochs))
        print(run,ftime(epochs[0][0]),ftime(epochs[-1][1]))
        continue
    events=list(csv.DictReader((D/(run+'.jfr.tsv')).open(encoding='utf8'),delimiter='\t'))
    for ev in events:ev['start']=int(ev['start']);ev['end']=int(ev['end'])
    th,raw,_,_=analyze.load(source/'client-timing.bin')
    main={tid for (tid,k),rs in raw.items() if k in(0,1,3,4,5,6) and rs}
    assert len(main)==1
    main=main.pop()
    timed={analyze.NAMES[k]:[(a,b) for a,b,_ in rs] for (tid,k),rs in raw.items() if tid==main}
    for r,(a,b),(ea,eb) in zip(rr,spans,epochs):
        ts={n:parse_span(rs,a,b) for n,rs in timed.items()}
        main_span=[v for rs in ts.values() for v in rs]
        in_frame=[e for e in events if e['start']<=eb and e['end']>=ea]
        samples=[e for e in in_frame if e['kind'] in ('jdk.NativeMethodSample','jdk.ExecutionSample') and e['id']=='1']
        def cuts(evs):return parse_span([(e['start'],e['end']) for e in evs],ea,eb)
        vm=[e for e in in_frame if e['kind'] in ('jdk.SafepointBegin','jdk.GCPhasePause','jdk.ExecuteVMOperation')]
        waits=[e for e in in_frame if e['kind'] in ('jdk.JavaMonitorEnter','jdk.JavaMonitorWait','jdk.ThreadPark','jdk.ZAllocationStall','jdk.FileRead','jdk.FileWrite') and e['id']=='1']
        output=dict(run=run,line=int(r['帧起点CSV行']),realSource=str(source),terrain=r['地形'],phase=r['阶段'],routeTick=r['航线tick'],
             frameMs=float(r['帧间隔毫秒']),diskStreak=r in cl,localStart=ftime(ea),localEnd=ftime(eb),
             epochStart=ea,epochEnd=eb,mainTimingName=th[main]['name'],dropped=sum(q['overflow'] for q in th.values()),
             chunkUnionMs=num(union(main_span)),chunkStageMs={n:num(union(v)) for n,v in ts.items() if v},vmMs=num(union(cuts(vm))),
             vmOps=[(e['kind'],e['detail'],num(union(cuts([e])))) for e in vm],mainWaitMs=num(union(cuts(waits))),
             mainWaits=[(e['kind'],e['detail'],num(union(cuts([e]))),e['stack']) for e in waits],
             mainSamples=[(e['kind'],e['thread'],e['os'],ftime(e['start']),e['stack']) if 'os' in e else (e['kind'],e['thread'],e['osThread'],ftime(e['start']),e['stack']) for e in samples])
        summ.append(output)
if '--prepare' not in sys.argv:
    (D/'逐帧对齐.json').write_text(json.dumps(summ,indent=2,ensure_ascii=False),encoding='utf8')
    for q in summ:
        print(q['run'][9:15],q['line'],q['localStart'],q['phase'],q['frameMs'],q['diskStreak'],'chunk',q['chunkUnionMs'],q['chunkStageMs'],'VM',round(q['vmMs'],2),'wait',round(q['mainWaitMs'],2),'samp',len(q['mainSamples']))
        for k,d,ms,stack in q['mainWaits']:
            if ms>=3:print('  ',k,d,round(ms,2),';'.join(stack.split(';')[:11]))
        for k,th,os,t,stack in q['mainSamples']:
            print('  ',k,t,';'.join(stack.split(';')[:10]))
