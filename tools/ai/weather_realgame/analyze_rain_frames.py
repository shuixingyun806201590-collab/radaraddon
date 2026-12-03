"""Join sky-to-sky diagnostics to measured phase windows using the same monotonic clock."""
import csv,json,math,re,sys,statistics
from pathlib import Path
run=Path(sys.argv[1]);text=(run/'rain-perf.txt').read_text()
assert 'result=PERF_FINISHED' in (run/'session.txt').read_text()
origin=int(re.search(r'TRACE_ORIGIN nano=(\d+)',text)[1])
files=list((run/'game').glob('farmesh-flight-*-frames.csv'));assert len(files)==1,files
samples=list(csv.DictReader((run/'rain-perf.csv').open()));rows=list(csv.DictReader(files[0].open()))
phase_ids=sorted({int(r["phase"]) for r in samples});windows={}
for phase in phase_ids:
 group=[r for r in samples if int(r['phase'])==phase]
 windows[phase]=((int(group[0]['nano'])-float(group[0]['frameMs'])*1e6-origin)/1e6,(int(group[-1]['nano'])-origin)/1e6)
parts=[('skyToSolid','solid_ms',None),('solidToTranslucent','transl_ms','solid_ms'),('translucentToLevelEvent','level_ms','transl_ms'),('levelEventToRenderEnd','render_end_begin_ms','level_ms'),('renderEndListeners','render_end_done_ms','render_end_begin_ms'),('endToNextStart','next_render_start_begin_ms','render_end_done_ms'),('nextStartListeners','next_render_start_done_ms','next_render_start_begin_ms'),('nextStartToSky','whole_ms','next_render_start_done_ms')]
phases={i:[] for i in phase_ids};slow=[]
for row in rows:
 start=float(row['t_ms']);whole=float(row['whole_ms']);end=start+whole
 phase=next((i for i,(lo,hi) in windows.items() if start>=lo and end<=hi),None)
 if phase is None:continue
 phases[phase].append(row)
 if whole<=50:continue
 slices={name:round(float(row[last])-(float(row[first]) if first else 0),3) for name,last,first in parts if row[last] and (not first or row[first])}
 slow.append({'phase':phase,'regional':phase in (1,2,5),'startMs':start,'wholeMs':whole,'segments':slices,'flipMs':row['flip_ms'],'pollMs':row['poll_ms'],'renderCpuMs':row['render_thread_cpu_ms'],'latestServerTickMs':row['server_tick_ms'],'gcCount':row['gc_n'],'gcMs':row['gc_ms'],'heapMiB':row['heap_used_mb'],'meshRenderMs':row['render_stage_ms'],'meshTickMs':row['tick_ms'],'meshAcceptMs':row['tiles_come_ms'],'levelEvents':row['level_end_events']})
result={'scope':'diagnostic event stage observations, not performance acceptance or exact vanilla method boundaries; flip/poll overlap tail intervals; latest server tick is not a causally matched server span; CPU timers may be coarse','trace':str(files[0]),'originNano':origin,'excluded':'warmup/boundary-overlapping rows, plus production recorder excludes gaps>=2sec','phases':{},'over50ms':slow}
for phase,group in phases.items():
 values=sorted(float(r['whole_ms']) for r in group)
 result['phases'][phase]={'frames':len(group),'maxMs':values[-1],'over50ms':sum(v>50 for v in values),'flipMaxMs':max(float(r['flip_ms']) for r in group if r['flip_ms']),'pollMaxMs':max(float(r['poll_ms']) for r in group if r['poll_ms'])}
(run/'rain-frame-summary.json').write_text(json.dumps(result,indent=2),encoding='utf8');print(json.dumps(result,indent=2))
