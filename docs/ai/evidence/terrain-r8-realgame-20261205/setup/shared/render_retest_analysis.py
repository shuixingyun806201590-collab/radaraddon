import csv,json,statistics,sys,math
from pathlib import Path
p=Path(sys.argv[1]);rows={}
for x in csv.DictReader((p/'whole-frame.csv').open()):
 r=rows.setdefault(int(x['row']),{'phase':int(x['phase'])});r[x['marker']]=tuple(int(x[k]) for k in ('nano','cpuNano','gpuNano','count'))
def stat(a):
 a=sorted(a)
 if not a:return {'n':0}
 return {'n':len(a),'meanMs':statistics.mean(a),'p50Ms':statistics.median(a),'p99Ms':a[min(len(a)-1,math.ceil(len(a)*.99)-1)],'maxMs':a[-1]}
pairs=[('wholeRun','runBegin','runEnd'),('gameRender','gameBegin','gameEnd'),('beforeRender','runBegin','gameBegin'),('afterRender','gameEnd','runEnd'),('flip','flipBegin','flipEnd'),('swap','swapBegin','swapEnd'),('poll','pollBegin','pollEnd'),('fpsLimit','limitBegin','limitEnd'),('prepareSky','gameBegin','sky'),('opaqueTerrain','sky','solid'),('cutoutMipped','solid','cutoutMipped'),('cutout','cutoutMipped','cutout'),('entities','cutout','entities'),('blockEntities','entities','blockEntities'),('translucent','blockEntities','translucent'),('tripwire','translucent','tripwire'),('particles','tripwire','particles'),('weather','particles','weather'),('lateLevel','weather','level'),('afterLevel','level','gameEnd'),('preSwap','gameEnd','swapBegin')]
out={'scope':'Diagnostic timing, includes instrumentation; GPU command-stream elapsed includes CPU submission gaps. Event stage ranges include other listeners and are not mod-exclusive. Nested fields overlap; do not sum them.','phases':{}}
for phase in [-99,*sorted(set(r['phase'] for r in rows.values()))]:
 valid=[r for r in rows.values() if 'runBegin' in r and 'runEnd' in r and (phase==-99 or r['phase']==phase)];parts={}
 for label,a,b in pairs:
  data={}
  for i,key in enumerate(['wall','renderThreadCpu','gpuElapsed']):
   ar=[(r[b][i]-r[a][i])/1e6 for r in valid if a in r and b in r and r[a][3]==r[b][3]==1 and r[a][i]>=0 and r[b][i]>=r[a][i]]
   data[key]=stat(ar)
  parts[label]=data
 out['phases'][str(phase)]={'frames':len(valid),'segments':parts}
long=[]
for key,r in rows.items():
 if 'runBegin' not in r or 'runEnd' not in r:continue
 ms=(r['runEnd'][0]-r['runBegin'][0])/1e6
 if ms>33.333:long.append({'row':key,'phase':r['phase'],'ms':ms,'startNano':r['runBegin'][0],'endNano':r['runEnd'][0]})
out['slowFrames']=sorted(long,key=lambda x:-x['ms'])
(p/'whole-analysis.json').write_text(json.dumps(out,indent=2))
for phase,data in out['phases'].items():
 print('PHASE',phase,'frames',data['frames'])
 for name in ['wholeRun','gameRender','beforeRender','afterRender','flip','swap','poll','fpsLimit','opaqueTerrain','entities','blockEntities','lateLevel','afterLevel']:
  d=data['segments'][name];print(name,[(k,round(v.get('meanMs',0),3),v['n']) for k,v in d.items()])
print('TOP SLOW',out['slowFrames'][:8])

if (p/'whole-scopes.csv').exists():
 scopeRows=list(csv.DictReader((p/'whole-scopes.csv').open()));summary={}
 for phase in ['flight','all',*sorted(set(x['phase'] for x in scopeRows),key=int)]:
  v=[x for x in scopeRows if (1<=int(x['phase'])<=8 if phase=='flight' else True if phase=='all' else x['phase']==phase)];groups={}
  for x in v:groups.setdefault(x['scope'],[]).append(x)
  summary[phase]={}
  for name,a in groups.items():
   summary[phase][name]={'wall':stat([int(x['wallNs'])/1e6 for x in a]),'cpu':stat([int(x['cpuNs'])/1e6 for x in a]),'calls':sum(int(x['calls']) for x in a),'framesCalled':sum(int(x['calls'])>0 for x in a)}
 (p/'whole-scope-analysis.json').write_text(json.dumps(summary,indent=2))
 print('FLIGHT SCOPES (nested, do not sum)')
 for name,d in sorted(summary['flight'].items(),key=lambda kv:-kv[1]['wall']['meanMs']):print(name,d)
# Run-to-run boundaries measure actual consecutive complete frame intervals; no phase crossing.
frames=[]
for r in sorted(rows):
 a,b=rows[r],rows.get(r+1,{})
 if a.get('phase')==b.get('phase') and 'runBegin' in a and 'runBegin' in b and 'runEnd' in a:
  frames.append({'phase':a['phase'],'ms':(b['runBegin'][0]-a['runBegin'][0])/1e6,'outsideMs':(b['runBegin'][0]-a['runEnd'][0])/1e6,'cpuMs':(a['runEnd'][1]-a['runBegin'][1])/1e6})
perf={}
for phase in ['flight',*sorted(set(x['phase'] for x in frames))]:
 a=[x for x in frames if 1<=x['phase']<=8] if phase=='flight' else [x for x in frames if x['phase']==phase];ms=sorted(x['ms'] for x in a)
 if not ms:continue
 perf[str(phase)]={'frames':len(a),'meanMs':statistics.mean(ms),'fps':1000/statistics.mean(ms),'low':1000/statistics.mean(ms[-math.ceil(len(ms)*.01):]),'over50':sum(x>50 for x in ms),'maxMs':ms[-1],'outsideMeanMs':statistics.mean(x['outsideMs'] for x in a),'renderCpuMeanMs':statistics.mean(x['cpuMs'] for x in a)}
(p/'whole-frame-rates.json').write_text(json.dumps(perf,indent=2));print('FLIGHT DIAGNOSTIC RATE',perf.get('flight'))
