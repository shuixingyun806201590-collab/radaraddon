from pathlib import Path
import csv,sys,json,re,statistics,math
p=Path(sys.argv[1]);start=int(sys.argv[2]) if len(sys.argv)>2 else 300
session=(p/'session.txt').read_text()
assert 'result=END\n' in session and 'flight=2200\n' in session, 'Incomplete run: diagnostic only, not acceptance'
trace=(p/'flight.txt').read_text()
assert 'class=net.minecraft.server.level.ServerPlayer' in trace and 'player=HseBench vehicle=Seat2Entity' in trace, 'Real player/camera binding not verified'
assert not re.search(r'^(ERROR|CLIENT_ERROR)',trace,re.M), 'Probe error'
assert sum(1 for _ in (p/'frames.csv').open())<60001, 'Frame buffer saturated'
def percent(values,p):
    a=sorted(values);return a[min(len(a)-1,math.ceil(len(a)*p)-1)] if a else None
frames=[int(r['frameNs'])/1e6 for r in csv.DictReader((p/'frames.csv').open()) if int(r['flightTick'])>=start]
rows=[r for r in csv.DictReader((p/'ticks.csv').open()) if int(r['flightTick'])>=start]
ticks=[int(r['tickNs'])/1e6 for r in rows]
ends=[int(r['endNs']) for r in rows]
intervals=[(b-a)/1e6 for a,b in zip(ends,ends[1:])]
tail=sorted(frames,reverse=True)[:max(1,math.ceil(len(frames)*.01))]
tracks=[]
for line in trace.splitlines():
 m=re.search(r'TRACK t=(\d+).*pos=\(([^,]+), ([^,]+), ([^)]+)\) speed=(\S+).*missiles=(\d+)',line)
 if m and int(m[1])>=start: tracks.append((int(m[1]),*map(float,m.group(2,3,4,5)),int(m[6])))
result={'path':str(p),'session':(p/'session.txt').read_text(),'fromTick':start,'frames':len(frames),
 'fps':1000/statistics.mean(frames) if frames else None,'onePercentLow':1000/statistics.mean(tail) if tail else None,
 'frameP95Ms':percent(frames,.95),'frameP99Ms':percent(frames,.99),'frameMaxMs':max(frames,default=0),'framesOver100Ms':sum(v>100 for v in frames),
 'tickEventMeanMs':statistics.mean(ticks) if ticks else None,'tickEventP95Ms':percent(ticks,.95),'tickEventMaxMs':max(ticks,default=0),
 'wallTps':(len(ends)-1)*1e9/(ends[-1]-ends[0]) if len(ends)>1 else None,'tickIntervalP95Ms':percent(intervals,.95),'tickIntervalMaxMs':max(intervals,default=0),
 'speedMedian':statistics.median(t[4] for t in tracks) if tracks else None,'altitudeRange':[min(t[2] for t in tracks),max(t[2] for t in tracks)] if tracks else [],'maxMissiles':max((t[5] for t in tracks),default=0)}
print(json.dumps(result,indent=2,ensure_ascii=False))
