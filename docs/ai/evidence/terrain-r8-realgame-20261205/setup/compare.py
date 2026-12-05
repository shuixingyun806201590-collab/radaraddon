from pathlib import Path
import csv,json,math,statistics,re,sys
P=Path(__file__).resolve().parent
labels=['A1','B1','B2','A2','A3','B3'];out=[]
def stats(a):
 a=sorted(a);return dict(frames=len(a),fps=1000/statistics.mean(a),low=1000/statistics.mean(a[-max(1,math.ceil(len(a)*.01)):]),over50=sum(x>50 for x in a),maxMs=max(a),p99Ms=a[math.ceil(len(a)*.99)-1])
for label in labels:
 path=P/(label+'-result.json')
 if not path.exists():continue
 rec=json.loads(path.read_text());run=Path(rec['run']);d=json.loads((run/'retest-summary.json').read_text());check=json.loads((run/'input-check.json').read_text())
 assert check['acceptedInput'],label
 rows={}
 for row in csv.DictReader((run/'whole-frame.csv').open()):
  if row['marker']=='runBegin':rows[int(row['row'])]=(int(row['phase']),int(row['nano']))
 phases={p:[] for p in [3,7]}
 for i,(p,t) in rows.items():
  if p in phases and i+1 in rows and rows[i+1][0]==p:phases[p].append((rows[i+1][1]-t)/1e6)
 ticks=list(csv.DictReader((run/'ticks.csv').open()));landing=[t for t in ticks if t['phase']=='landing']
 clients=[r for r in csv.DictReader((run/'chunk-client.csv').open()) if r['phase']=='landing'];stable=next((r for r in clients if r['stopped']=='1'),None)
 full=[r for r in clients if r['full13Missing']=='0'];afterStable=next((r for r in full if stable and int(r['nano'])>=int(stable['nano'])),None)
 recovery={'stableOnSurfaceObserved':stable is not None,'lastFull13Missing':next((int(r['full13Missing']) for r in reversed(clients) if int(r['full13Missing'])>=0),None),'clientLoaded13AfterStableSeconds':(int(afterStable['nano'])-int(stable['nano']))/1e9 if afterStable else None,'note':'Client chunk presence, not proof every mesh finished rendering.'}
 bg={}
 if (run/'dh-jfr.tsv').exists():
  for row in csv.DictReader((run/'dh-jfr.tsv').open(),delimiter='\t'):
   if row['metric']=='DHcategory':bg[row['threadOrCategory']]=bg.get(row['threadOrCategory'],0)+int(row['value'])
 item=dict(label=label,run=str(run),version=rec['version'],flight=d['flight'],up1=stats(phases[3]),up2=stats(phases[7]),acceleration=stats(phases[3]+phases[7]),server=d['server'],dhSamples=bg,recovery=recovery);out.append(item)
(P/'comparison.json').write_text(json.dumps(out,indent=2))
with (P/'comparison.csv').open('w',newline='') as f:
 w=csv.writer(f);w.writerow(['label','variant','phase','frames','fps','low1pct','framesOver50ms','maxMs','p99Ms'])
 for r in out:
  for phase in ['flight','up1','up2','acceleration']:
   s=r[phase];w.writerow([r['label'],r['version'],phase,*[s.get(k) for k in ['frames','fps','low','over50','maxMs','p99Ms']]])
for r in out:print(r['label'],{k:round(r['flight'][k],2) for k in ['fps','low','maxMs']},'over50',r['flight']['over50'],'accel',r['acceleration'],'DH',r['dhSamples'],'recovery',r['recovery'])
