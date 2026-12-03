from pathlib import Path
import os,sys,subprocess,hashlib,json,csv,statistics
P=Path(__file__).resolve().parent
sys.path.insert(0,str(P));import route_analyze as analyze
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
jars={'base':P/'baseline-b7fc9a189f1a.jar','candidate':P/'weather-d6bcd59f86c3.jar'}
inputs={str(p):sha(p) for p in [*jars.values(),P/'route-probe.jar',P/'route_run.py',P/'route_launch.py',P/'route_analyze.py']}
state=P/'weather-route-series.json'
d=json.loads(state.read_text()) if state.exists() else {'inputs':inputs,'runs':[]}
assert d['inputs']==inputs
save=lambda:state.write_text(json.dumps(d,ensure_ascii=False,indent=2))
save()
env=os.environ.copy()
for k in list(env):
 if k.startswith(('CLOUD_','CHUNK_','HAIHOU_','LOW30_')) or k=='JAVA_TOOL_OPTIONS':env.pop(k)
equal=('probe','templateSha256','planeSha256','heapMB','viewDistance','distant','modCount','optionsSha256','dhConfigSha256','riderConfigSha256','options','renderWidth','renderHeight','javaSha256','gcProfile','runtimeProfile','terrainProvenance','seedInputFiles','sparkBackgroundProfiler')
order=['base','candidate','candidate','base','base','candidate']
ref=d['runs'][0]['result']['settings'] if d['runs'] else None
for i in range(len(d['runs']),6):
 role=order[i];pair=i//2+1;log=P/f'weather-pair-{pair}-{role}.log'
 if not log.exists():
  print('START',pair,role,flush=True)
  with log.open('xb') as f:rc=subprocess.run([sys.executable,'-X','utf8',str(P/'route_launch.py'),role,str(jars[role])],env=env,stdout=f,stderr=subprocess.STDOUT).returncode
  assert rc==0,(log,rc)
 else:print('RECOVER completed recorded leg',pair,role,flush=True)
 run=Path(log.read_text(encoding='utf8').splitlines()[0].strip())
 score=analyze.read(run,formal=True);settings=score['settings'];ref=ref or settings
 assert all(settings[k]==ref[k] for k in equal),{k:(ref[k],settings[k]) for k in equal if settings[k]!=ref[k]}
 assert settings['jarSha256'].lower()==sha(jars[role]) and settings['probe']==sha(P/'route-probe.jar')
 frames=list(csv.DictReader((run/'frames.csv').open()))[1:]
 for key,phases in [('overall',analyze.PHASES),('low',('low1','low2'))]:score[key]['avgFps']=1000/statistics.mean(float(r['frameMs']) for r in frames if r['phase'] in phases)
 witness=(run/'render-witness.txt').read_text();score['renderWitness']=witness
 assert 'actualWidth=2560\nactualHeight=1600\n' in witness and 'changedSize=0\n' in witness
 weather=list(csv.DictReader((run/'weather-route.csv').open())) if (run/'weather-route.csv').exists() else None
 score['rainWitness']=({'samples':len(weather),'active':sum(r['regionalPrecipitation']=='true' for r in weather),'audibleWet':sum(float(r['soundGain'])>.01 for r in weather)} if weather is not None else {'unavailable':'Observer end callback gated by active=false. Same frozen probe retained for A/B integrity; these runs cannot certify wet-rain workload.'})
 d['runs'].append({'pair':pair,'role':role,'result':score});save()
 print('END',pair,role,'avg',score['overall']['avgFps'],'low',score['overall']['fps1pctLow'],'lowAltitude',score['low']['fps1pctLow'],'over50',score['overall']['over50'],'tps',score['server']['tps'],flush=True)
