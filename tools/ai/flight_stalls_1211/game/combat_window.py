"""Diagnostic windows only: combat destruction is not an END acceptance pass."""
from pathlib import Path
import csv, json, re, statistics, sys
from datetime import datetime, timedelta
p=Path(sys.argv[1]); lo=int(sys.argv[2]) if len(sys.argv)>2 else 300; hi=int(sys.argv[3]) if len(sys.argv)>3 else 1000
trace=(p/'flight.txt').read_text()
m=re.search(r'FLIGHT_BEGIN epoch=(\S+) ns=(\d+)',trace)
epoch=datetime.fromisoformat(m[1].replace('Z','+00:00')); origin=int(m[2])
rows=[r for r in csv.DictReader((p/'ticks.csv').open()) if lo<=int(r['flightTick'])<=hi]
frames=[int(r['frameNs'])/1e6 for r in csv.DictReader((p/'frames.csv').open()) if lo<=int(r['flightTick'])<=hi]
ends=[int(r['endNs']) for r in rows]; times=[int(r['tickNs'])/1e6 for r in rows]
def utc(ns): return (epoch+timedelta(microseconds=(ns-origin)/1000)).isoformat()
def quantile(a,q): return sorted(a)[min(len(a)-1,int(len(a)*q))]
result=dict(diagnosticOnly=True,path=str(p),session=(p/'session.txt').read_text(),window=[lo,hi],ticks=len(rows),wallTps=(len(ends)-1)*1e9/(ends[-1]-ends[0]),tickMeanMs=statistics.mean(times),tickP95Ms=quantile(times,.95),tickMaxMs=max(times),fps=1000/statistics.mean(frames),frameP99Ms=quantile(frames,.99),frameMaxMs=max(frames))
result['worstTicks']=[dict(tick=int(r['flightTick']),ms=int(r['tickNs'])/1e6,start=utc(int(r['endNs'])-int(r['tickNs'])),end=utc(int(r['endNs']))) for r in sorted(rows,key=lambda r:int(r['tickNs']),reverse=True)[:6]]
print(json.dumps(result,indent=2))
