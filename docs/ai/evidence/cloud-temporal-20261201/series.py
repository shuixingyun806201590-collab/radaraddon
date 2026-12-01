"""Frozen high-resolution AB/BA pairs. No screenshots, profiling or source edits."""
from pathlib import Path
import os,sys,subprocess,hashlib,json,csv,statistics
P=Path(__file__).resolve().parent;sys.path.insert(0,str(P));import analyze
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(d):(P/'series.json').write_text(json.dumps(d,indent=2)+'\n')
jars={'base':P.parent/'chunk-r1-1201/candidate-b5815e93e.jar','candidate':Path(json.loads((P/'candidate.json').read_text())['frozen'])}
probe=P/'render-probe.jar';inputs={str(p):sha(p) for p in [*jars.values(),probe,P/'run.py',P/'launch.py',P/'analyze.py']}
d=json.loads((P/'series.json').read_text()) if (P/'series.json').exists() else dict(inputs=inputs,runs=[])
assert d['inputs']==inputs;save(d)
env=os.environ.copy()
for k in list(env):
 if k.startswith(('CLOUD_','CHUNK_','HAIHOU_','LOW30_')) or k=='JAVA_TOOL_OPTIONS':env.pop(k)
env.update(CHUNK_PROBE=str(probe),CHUNK_PHOTOS='false',CHUNK_SENTINEL='false',CHUNK_ADAPTIVE='true',CLOUD_DISABLED='false',CLOUD_PHOTOS='false',CLOUD_DIAGNOSTICS='none',CLOUD_GC_PROFILE='production',CLOUD_WIDTH='2560',CLOUD_HEIGHT='1600')
equal=('probe','templateSha256','planeSha256','heapMB','viewDistance','distant','modCount','optionsSha256','dhConfigSha256','riderConfigSha256','options','renderWidth','renderHeight','javaSha256','gcProfile','runtimeProfile','terrainProvenance','seedInputFiles','sparkBackgroundProfiler','adaptiveFlightRadius')
ref=d['runs'][0]['result']['settings'] if d['runs'] else None
order=['base','candidate','candidate','base']
for i in range(len(d['runs']),4):
 role=order[i];pair=i//2+1;log=P/f'pair-{pair}-{role}.log';assert not log.exists(),log
 print('START',pair,role,flush=True)
 with log.open('xb') as f:rc=subprocess.run([sys.executable,'-X','utf8',str(P/'launch.py'),role,str(jars[role])],env=env,stdout=f,stderr=subprocess.STDOUT).returncode
 assert rc==0,(log,rc)
 run=Path(log.read_text(encoding='utf8').splitlines()[0].strip())
 score=analyze.read(run,formal=True);settings=score['settings'];ref=ref or settings
 assert all(settings[k]==ref[k] for k in equal),{k:(ref[k],settings[k]) for k in equal if settings[k]!=ref[k]}
 assert settings['jarSha256'].lower()==sha(jars[role]) and settings['probe']==sha(probe)
 frames=list(csv.DictReader((run/'frames.csv').open()))[1:]
 for key,phases in [('overall',analyze.PHASES),('low',('low1','low2'))]:
  score[key]['avgFps']=1000/statistics.mean(float(r['frameMs']) for r in frames if r['phase'] in phases)
 text=(run/'render-witness.txt').read_text();score['renderWitness']=text
 assert 'actualWidth=2560\nactualHeight=1600\n' in text and 'changedSize=0\n' in text
 assert ('historyWidth=960\nhistoryHeight=600' if role=='candidate' else 'historyWidth=1280\nhistoryHeight=800') in text
 d['runs'].append(dict(pair=pair,role=role,result=score));save(d)
 print('END',pair,role,'fps',score['overall']['avgFps'],'low',score['overall']['fps1pctLow'],'lowAltitudeLow',score['low']['fps1pctLow'],'>50',score['overall']['over50'],'tps',score['server']['tps'],flush=True)
