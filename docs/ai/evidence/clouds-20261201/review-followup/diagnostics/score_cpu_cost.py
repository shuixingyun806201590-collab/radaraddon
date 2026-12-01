from pathlib import Path
import csv,json,math,statistics,sys,bisect
p=Path(sys.argv[1]); rows=list(csv.DictReader((p/'cloud-cpu-cost.csv').open()))
frames=list(csv.DictReader((p/'frames.csv').open()))
measured=[r for r in frames[1:] if r['phase'] not in ('approach','ended')]
def stats(values):
 v=sorted(values)
 return dict(n=len(v),medianMs=statistics.median(v),p95Ms=v[math.ceil(.95*len(v))-1],p99Ms=v[math.ceil(.99*len(v))-1],maxMs=max(v)) if v else {}
names=['stateSave','stateRestore','depthCopy','captureHandler','drawHandler','embUpdateChunks','embUploadChunks','embProcessBuildResults','farMeshUpload','clientTick','mainTasks','present','chunkPacket','gameRender','fpsLimit']
result={'run':p.name,'diagnosticOnly':True,'scopes':{}}
ends=[int(f['nano']) for f in frames]
for r in rows:
 at=bisect.bisect_left(ends,int(r['startNano'])+int(r['cpuNs']))
 r['phase']=frames[at]['phase'] if at<len(frames) else 'ended'
for kind,name in enumerate(names):
 chosen=[r for r in rows if int(r['kind'])==kind and r['phase'] not in ('approach','ended')]
 if not chosen:continue
 result['scopes'][name]={'all':stats([int(r['cpuNs'])/1e6 for r in chosen]),'lowSpeed':stats([int(r['cpuNs'])/1e6 for r in chosen if r['phase'] in ('low1','low2')])}
byFrame={}
for r in rows:
 at=bisect.bisect_left(ends,int(r['startNano'])+int(r['cpuNs']))
 if at>=len(ends):continue
 key=ends[at]; kind=int(r['kind']); scope=byFrame.setdefault(key,{})
 scope[kind]=scope.get(kind,0)+int(r['cpuNs'])/1e6
slow=sorted(measured,key=lambda x:float(x['frameMs']),reverse=True)[:math.ceil(.01*len(measured))]
result['slowestOnePercent']=[dict(nano=int(f['nano']),frameMs=float(f['frameMs']),phase=f['phase'],costMs={names[k]:v for k,v in byFrame.get(int(f['nano']),{}).items()}) for f in slow]
result['measuredFrames']=stats([float(f['frameMs']) for f in measured])
(p/'cloud-cpu-cost-summary.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps({k:v for k,v in result.items() if k!='slowestOnePercent'},indent=2))
print('Worst five frames:',json.dumps(result['slowestOnePercent'][:5],indent=2))
