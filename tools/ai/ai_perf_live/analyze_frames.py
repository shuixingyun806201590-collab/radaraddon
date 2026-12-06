"""Summarize the isolated 0/1/4/8 held-hull experiment; never call it flight acceptance."""
from pathlib import Path
import argparse,csv,json,math,re,statistics
ROOT=Path(__file__).resolve().parents[3]
BASE=ROOT/'build/ai-perf-live';GAME=BASE/'game';OUT=BASE/'run'
def quant(v,q):return sorted(v)[max(0,min(len(v)-1,math.ceil(len(v)*q)-1))] if v else None
def analyze():
 text=(OUT/'probe.log').read_text(encoding='utf-8')
 metadata=json.loads((OUT/'manifest.json').read_text(encoding='utf8'))
 result={'fps_comparison_valid':metadata.get('fps_comparison_valid'),'heapMiB':metadata.get('heapMiB'),'experiment':metadata.get('mode','count-baseline'),'complete':'END stages=8' in text,'mode':'held real TAOV hulls; not flying combat','runs':[]}
 for line in text.splitlines():
  m=re.search(r'STOP (n\d+-(?:front|back)) .*?saved (farmesh-flight-\d+)\.txt',line)
  if not m:continue
  label,name=m.groups();path=GAME/(name+'-frames.csv')
  with path.open(encoding='utf-8-sig') as f:rows=list(csv.DictReader(f))
  if not rows:continue
  numeric={}
  for key in rows[0]:
   numeric[key]=[float(r[key]) for r in rows if r.get(key) not in (None,'')]
  frame_key=next((k for k in ('frame_ms','whole_ms','ms') if k in numeric),None)
  if frame_key is None:
   raise RuntimeError('Unknown frame header: '+str(list(numeric)))
  frames=[v for v in numeric[frame_key] if v>0]
  slow=sorted(frames,reverse=True)[:max(1,math.ceil(len(frames)*.01))]
  item={'label':label,'file':str(path),'frames':len(frames),'seconds':sum(frames)/1000,'mean_fps':1000/statistics.mean(frames),'low1_fps':1000/statistics.mean(slow),'p95_ms':quant(frames,.95),'p99_ms':quant(frames,.99),'max_ms':max(frames),'over50':sum(v>50 for v in frames)}
  for k in ('render_thread_cpu_ms','server_tick_ms','flip_ms','poll_ms','gc_ms','heap_used_mb'):
   vals=[v for v in numeric.get(k,[]) if v>=0]
   if vals:item[k]={'mean':statistics.mean(vals),'p95':quant(vals,.95),'max':max(vals)}
  if metadata.get('mode')=='cull-ab':
   item['culling_enabled']=int(label.split('-')[0][1:]) in (1,2)
   count=re.search(r'CULL '+re.escape(label)+r' considered=(\d+) rejected=(\d+)',text)
   if count:item['considered']=int(count[1]);item['rejected']=int(count[2])
  result['runs'].append(item)
 (OUT/'frame-summary.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
 for x in result['runs']:print(x['label'],'frames',x['frames'],'mean/1%low',round(x['mean_fps'],1),round(x['low1_fps'],1),'p95ms',round(x['p95_ms'],2),'CPUms',round(x.get('render_thread_cpu_ms',{}).get('mean',-1),2))
 print('complete',result['complete'])
if __name__=='__main__':analyze()
