from pathlib import Path
import csv,json,re,math,sys

def stats(rows):
 times=sorted(float(r["frameNs"])/1e6 for r in rows)
 if not times:return {}
 n=len(times);tail=times[-max(1,math.ceil(n*.01)):]
 return {"frames":n,"mean_fps":1000/(sum(times)/n),"one_percent_low":1000/(sum(tail)/len(tail)),"p99_ms":times[min(n-1,math.ceil(.99*n)-1)],"max_ms":times[-1],"over50":sum(t>50 for t in times),"over100":sum(t>100 for t in times)}
for arg in sys.argv[1:]:
 p=Path(arg);data={"run":p.name}
 rows=list(csv.DictReader((p/"craft-frames.csv").open())) if (p/"craft-frames.csv").exists() else []
 data["flight_after_warmup"]=stats([r for r in rows if 400<=int(r["flightTick"])<4400])
 for name,lo,hi in [("horizontal",400,2000),("climb",2000,2800),("dive",2800,3600),("recover",3600,4000)]:data[name]=stats([r for r in rows if lo<=int(r["flightTick"])<hi])
 lines=(p/"craft-flight.txt").read_text(encoding="utf-8").splitlines() if (p/"craft-flight.txt").exists() else []
 points=[]
 for line in lines:
  m=re.search(r"TRACK t=(\d+) mps=([^ ]+) vx=([^ ]+) vy=([^ ]+) vz=([^ ]+) gate=(true|false)",line)
  if m:
   tick=int(m[1]);speed,vx,vy,vz=map(float,m.group(2,3,4,5));points.append((tick,speed,math.hypot(vx,vz),abs(vy),m[6]=="true","flying=true" in line,line))
 vertical=[r for r in points if r[1]>=200 and r[2]<100 and r[3]>150]
 data["vertical_qualified_samples"]=len(vertical);data["vertical_gate_false"]=sum(not r[4] for r in vertical)
 data["vertical_flying_false"]=sum(not r[5] for r in vertical)
 data["vertical_radius_examples"]=[r[6] for r in vertical[::max(1,len(vertical)//5)]][:6]
 contact=(p/"flight-radar-cases.txt").read_text(encoding="utf-8").splitlines() if (p/"flight-radar-cases.txt").exists() else []
 data["contact_results"]=[s for s in contact if s.startswith(("RESULT", "END", "RAY_READONLY"))]
 data["carrier_results"]=[s for s in contact if s.startswith(("CARRIER FIRE", "CARRIER RESULT", "CARRIER INCOMPLETE"))]
 data["carrier_passed"]=any(s.startswith("CARRIER RESULT") and "passed=true" in s for s in contact)
 data["comparison_validated"]=False # Requires an undisturbed, identical-route paired run; never inferred from END.
 data["flight_terminal"]=[s for s in lines if s.startswith(("END", "ERROR"))]
 (p/"batch-summary.json").write_text(json.dumps(data,indent=2),encoding="utf-8")
 print(json.dumps(data,ensure_ascii=False))
