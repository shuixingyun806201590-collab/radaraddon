"""Recalculate real frame intervals and server tick work from completed flight journals."""
import argparse
import csv
import json
import math
import sys
from dataclasses import dataclass
from pathlib import Path

HERE = Path(__file__).resolve().parent
W = HERE.parent
OFF = W.parent / 'transition-spark-r9-1130'
sys.path.insert(0, str(W))
import score

TERRAIN = {'cold': '全新地形', 'disk': '磁盘已有', 'resident': '已驻留'}
MODE = {'base': '旧 C127 · 自动', 'auto': 'R9 · 自动', 'manual': 'R9 · 手动'}
PH = dict(zip(score.PHASES[1:-1], ('第一次减速','第一次低速','第一次加速','第一次高速','第二次减速','第二次低速','第二次加速','第二次高速')))
SHA = {'base': 'c1272734827e7e5c38f2cd7ffcacc374aa5b7ade06066d2e5117439694f39f14', 'auto': '7d270f250ae89af53438bd9625f4d2231842d763894f4f949a2229ba3c5e44da'}
SHA['manual'] = SHA['auto']
FIX = score.FIXED + ('probe', 'companionSha', 'modCount', 'terrainProvenance', 'seedInputFiles')

@dataclass
class Interval:
    run: str
    line: int
    phase: str
    route_tick: int
    begin_ns: int
    end_ns: int

    @property
    def ms(self):
        return (self.end_ns-self.begin_ns)/1e6

@dataclass
class Flight:
    run: Path
    regime: str
    mode: str
    rep: int
    intervals: list
    brake_gaps: list
    brake_work: list
    route_work: list

    @property
    def labels(self):
        return {'地形':TERRAIN[self.regime], '配置':MODE[self.mode], '轮次':self.rep, '统计组':'预定正式' if self.rep<=3 else '独立补测', '实飞编号':self.run.name}

def load(path):
    return json.loads(path.read_text(encoding='utf8'))

def entries(allow_partial):
    audit = load(W/'r9-audit-summary.json')
    off_report = load(OFF/'A-B.json')
    refs = {}
    out = []
    wanted = set((k,i) for k in TERRAIN for i in (1,2,3)) | {('disk',4)}
    for group in audit['normalGroups']:
        mode = {'base':'base','candidate':'auto'}[group['role']]
        reg = group['regime']
        assert len(group['runs'])==3 and group['qualifiedRuns']==3
        for i,name in enumerate(sorted(group['runs']),1):
            run = Path(name)
            meta = load(run/'settings.json')
            cur = {key:meta[key] for key in FIX}
            refs.setdefault(reg,cur)
            assert cur == refs[reg], (run,'mismatched settings')
            record = audit['perRun'][run.name]
            assert record['qualified']
            out.append((run,reg,mode,i,record['metrics']))
    for p in sorted((OFF/'receipts').glob('*.json')):
        receipt = load(p)
        run,reg,i = Path(receipt['run']),receipt['regime'],receipt['index']
        wanted.remove((reg,i))
        assert receipt['sha']==SHA['manual']
        m=load(run/'settings.json')
        assert refs[reg]=={k:m[k] for k in FIX}
        metrics = off_report['runDetails'].get(run.name,{})
        if metrics:
            assert metrics['qualified']
        elif not allow_partial:
            raise RuntimeError(f'{run.name} still awaiting full route qualification in A-B.json')
        out.append((run,reg,'manual',i,metrics.get('metrics')))
    if wanted and not allow_partial:
        raise RuntimeError(f'Missing flight receipts: {sorted(wanted)}')
    return out,wanted

def flight(run,regime,mode,rep,expected):
    m=load(run/'settings.json')
    assert (m['jarSha256'],m['sparkBackgroundProfiler'],m['viewDistance'],m['distant'],m['regime']) == (SHA[mode],mode!='manual',13,256,regime)
    assert 'result=END' in (run/'session.txt').read_text().splitlines()
    assert (m['options']['enableVsync'],m['options']['maxFps'])==('true','120')
    frame_rows = score.read_rows(run/'frames.csv')
    tick_rows = score.read_rows(run/'ticks.csv')
    intervals = [Interval(run.name,i,a['phase'],int(a['routeTick']),int(a['nano']),int(b['nano']))
                 for i,(a,b) in enumerate(zip(frame_rows,frame_rows[1:]),2) if a['phase'] in PH]
    assert all(fr.ms>0 for fr in intervals)
    assert set(fr.phase for fr in intervals)==set(PH)
    assert all(a['thirdPersonMounted']=='1' for a in frame_rows if a['phase'] in PH)
    work,brake,gaps = [],[],[]
    for i,(a,b) in enumerate(zip(tick_rows,tick_rows[1:]),2):
        if a['phase'] in PH:
            entry = ((int(a['endNano'])-int(a['startNano']))/1e6,run.name,a['phase'],i,int(a['routeTick']))
            work.append(entry)
            if a['phase'].startswith(('down','low')):
                brake.append(entry)
        if b['phase'].startswith(('down','low')) and int(b['routeTick'])==int(a['routeTick'])+1:
            gaps.append((int(b['startNano'])-int(a['startNano']))/1e6)
    f = Flight(run,regime,mode,rep,intervals,gaps,brake,work)
    if expected:
        assert score.frames_summary([v.ms for v in intervals])==expected['wholeFrame'], run
        assert score.tick_summary([v[0] for v in brake],gaps)==expected['downAndLowTick'], run
        assert round(max(work)[0],4)==expected['wholeTick']['worstMs'], run
    return f

def streak_length(intervals):
    cur=peak=0
    last=None
    for v in intervals:
        if v.ms>50:
            cur = cur+1 if last and last[0]==v.run and last[1]+1==v.line else 1
            peak=max(peak,cur)
        else:
            cur=0
        last=(v.run,v.line)
    return peak

def summarize(flights):
    intervals=[v for f in flights for v in f.intervals]
    durations=sorted(x.ms for x in intervals)
    n=len(durations)
    total=math.fsum(durations)
    slow=math.ceil(n*.01)
    counts=[sum(x>cut for x in durations) for cut in (50,100)]
    worst=max(intervals,key=lambda x:x.ms)
    brake_worst=max(v for f in flights for v in f.brake_work)
    route_worst=max(v for f in flights for v in f.route_work)
    gaps=[x for f in flights for x in f.brake_gaps]
    return {'轮数':len(flights),'帧间隔数':n,'航线秒数':round(total/1000,6),
            '平均FPS':round(1000*n/total,4),'1% low FPS':round(1000*slow/math.fsum(durations[-slow:]),4),
            'P99 毫秒':durations[math.ceil(.99*n)-1],
            '>50 毫秒次数':counts[0],'>50 每分钟':round(counts[0]*60000/total,4),
            '>100 毫秒次数':counts[1],'>100 每分钟':round(counts[1]*60000/total,4),
            '最长帧毫秒':worst.ms,'最长连续>50帧数':max(streak_length(f.intervals) for f in flights),
            '最长帧阶段':PH[worst.phase],'最长帧实飞':worst.run,'最长帧CSV行':worst.line,
            '减速及低速TPS':round(1000*len(gaps)/math.fsum(gaps),4),'减速及低速最长tick毫秒':brake_worst[0],
            '减速及低速最长tick阶段':PH[brake_worst[2]],'减速及低速最长tick实飞':brake_worst[1],'减速及低速最长tickCSV行':brake_worst[3],
            '全程最长tick毫秒':route_worst[0],'全程最长tick阶段':PH[route_worst[2]],
            '全程最长tick实飞':route_worst[1],'全程最长tickCSV行':route_worst[3]}

def write_csv(name, rows, directory):
    with (directory/name).open('w',newline='',encoding='utf-8-sig') as f:
        writer=csv.DictWriter(f,fieldnames=list(rows[0])); writer.writeheader(); writer.writerows(rows)

def compare_cohorts(groups):
    audit=load(W/'r9-audit-summary.json')
    official={(TERRAIN[g['regime']],MODE['base' if g['role']=='base' else 'auto']):g['metrics']
              for g in audit['normalGroups']}
    off=load(OFF/'A-B.json')
    for regime,terrain in TERRAIN.items():
        g=off['groups'][regime+'/off']
        assert g['n']==3
        official[(terrain,MODE['manual'])]=g['metrics']
    assert len(groups)==len(official)==9
    for g in groups:
        ref=official[g['地形'],g['配置']]
        f,t=ref['wholeFrame'],ref['downAndLowTick']
        assert (g['帧间隔数'],g['1% low FPS'],g['>50 毫秒次数'],g['>50 每分钟'])==(
            f['n'],f['fps1pctLow'],f['thresholdsMs']['50.0']['count'],f['thresholdsMs']['50.0']['perMinute'])
        assert (round(g['最长帧毫秒'],4),g['减速及低速TPS'],round(g['减速及低速最长tick毫秒'],4))==(
            f['worstMs'],t['tps'],t['worstMs'])

def products(flights,out,final):
    byrun=[]; groups=[]; events=[]; phases=[]
    for f in flights:
        byrun.append(f.labels|summarize([f])|{'原始目录':str(f.run),
                     'frames.csv SHA256':score.sha(f.run/'frames.csv'),'ticks.csv SHA256':score.sha(f.run/'ticks.csv')})
        for phase in PH:
            vs=[v.ms for v in f.intervals if v.phase==phase]
            phases.append(f.labels|{'阶段代码':phase,'阶段':PH[phase],'帧间隔数':len(vs),'阶段秒数':round(sum(vs)/1000,6),
                           '>50 毫秒次数':sum(v>50 for v in vs),'>100 毫秒次数':sum(v>100 for v in vs),'最长帧毫秒':max(vs)})
        for x in f.intervals:
            if x.ms>50:
                events.append(f.labels|{'阶段代码':x.phase,'阶段':PH[x.phase],'帧间隔毫秒':x.ms,'航线tick':x.route_tick,'帧起点CSV行':x.line,
                                '起点纳秒':x.begin_ns,'终点纳秒':x.end_ns,'超过100毫秒':int(x.ms>100)})
    for t in TERRAIN:
        for m in MODE:
            cohort=[f for f in flights if f.regime==t and f.mode==m and f.rep<=3]
            if cohort:
                groups.append({'地形':TERRAIN[t],'配置':MODE[m]}|summarize(cohort))
    assert len(events)==sum(row['>50 毫秒次数'] for row in byrun)==sum(row['>50 毫秒次数'] for row in phases)
    assert sum(x['超过100毫秒'] for x in events)==sum(row['>100 毫秒次数'] for row in byrun)
    assert sum(q['>50 毫秒次数'] for q in groups)==sum(q['>50 毫秒次数'] for q in byrun if q['轮次']<=3)
    if final:
        assert len(byrun)==28 and len({f.run for f in flights})==28
        compare_cohorts(groups)
    write_csv('逐轮.csv',byrun,out);write_csv('正式合并.csv',groups,out)
    write_csv('各阶段.csv',phases,out);write_csv('慢帧明细.csv',events,out)
    return byrun,groups,phases

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--partial',action='store_true',help='write an incomplete quality-check copy in preview/')
    args=parser.parse_args()
    files,missing=entries(args.partial)
    out=(HERE/'preview') if args.partial else HERE
    out.mkdir(exist_ok=True)
    runs=[flight(*row) for row in files]
    runs.sort(key=lambda f:(list(TERRAIN).index(f.regime),list(MODE).index(f.mode),f.rep))
    byrun,groups,phases=products(runs,out,not args.partial)
    from presentation import chart, report
    chart(byrun,groups,out,partial=bool(missing))
    report(byrun,groups,phases,out,partial=bool(missing))
    print('runs',len(runs),'formal groups',len(groups),'missing',sorted(missing))
