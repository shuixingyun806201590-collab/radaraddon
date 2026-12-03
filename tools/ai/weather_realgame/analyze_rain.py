import csv,json,math,statistics,sys
from pathlib import Path
run=Path(sys.argv[1]);rows=list(csv.DictReader((run/'rain-perf.csv').open()));data=[]
for phase in range(6):
 group=[x for x in rows if int(x['phase'])==phase];frames=[float(x['frameMs']) for x in group]
 new=phase in (1,2,5);rains=[float(x['rainLevel']) for x in group]
 valid=bool(group) and len(group)>=300 and min(rains)>=.79 and all((x['regionalActive']=='true')==new for x in group)
 if not frames:data.append({'phase':phase,'qualified':False,'frames':0});continue
 worst=sorted(frames,reverse=True)[:max(1,math.ceil(len(frames)*.01))]
 data.append({'phase':phase,'newRain':new,'qualified':valid,'frames':len(group),'seconds':sum(frames)/1000,'rainMin':min(rains),'rainMax':max(rains),'avgFps':1000/statistics.mean(frames),'onePercentLow':1000/statistics.mean(worst),'over33ms':sum(x>1000/30 for x in frames),'over50ms':sum(x>50 for x in frames),'maxMs':max(frames)})
completed='result=PERF_FINISHED' in (run/'session.txt').read_text()
result={'scope':'same candidate cloud/weather; vanilla precipitation versus regional renderer, six alternating fixed-position phases; identical repeated 600-tick weather, not old/new whole-mod flight or final user audio','qualified':completed and all(x['qualified'] for x in data),'phases':data}
if result['qualified']:
 result['medians']={('regional' if new else 'vanilla'):{k:statistics.median(x[k] for x in data if x['newRain']==new) for k in ['avgFps','onePercentLow','over50ms']} for new in [False,True]}
(run/'rain-summary.json').write_text(json.dumps(result,indent=2),encoding='utf8');print(json.dumps(result,indent=2))
