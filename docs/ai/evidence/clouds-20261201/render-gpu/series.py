"""Three frozen AB/BA/AB pairs using existing real VS low/high transition route."""
from pathlib import Path
import os,sys,subprocess,hashlib,json,statistics,csv
P=Path(__file__).resolve().parent
OLD=P.parent/'chunk-r1-1201'
sys.path.insert(0,str(OLD));import analyze
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(data):(P/'series.json').write_text(json.dumps(data,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
jars={'base':OLD/'candidate-b5815e93e.jar','candidate':P/'candidate-4cb20715b.jar'}
probe=P/'render-probe.jar'
inputs={str(p):sha(p) for p in [*jars.values(),probe,OLD/'run.py',OLD/'launch.py',OLD/'analyze.py']}
data=json.loads((P/'series.json').read_text()) if (P/'series.json').exists() else dict(inputs=inputs,runs=[])
assert data['inputs']==inputs;save(data)
env=os.environ.copy()
for k in list(env):
    if k.startswith(('CLOUD_','CHUNK_','HAIHOU_','LOW30_')):env.pop(k)
env.update(CHUNK_PROBE=str(probe),CHUNK_PHOTOS='false',CHUNK_SENTINEL='false',CHUNK_ADAPTIVE='true',CLOUD_DISABLED='false',CLOUD_PHOTOS='false',CLOUD_DIAGNOSTICS='none',CLOUD_GC_PROFILE='production',CLOUD_WIDTH='1600',CLOUD_HEIGHT='900')
order=['base','candidate','candidate','base','base','candidate']
equal=('probe','templateSha256','planeSha256','heapMB','viewDistance','distant','modCount','optionsSha256','dhConfigSha256','riderConfigSha256','options','renderWidth','renderHeight','javaSha256','gcProfile','runtimeProfile','terrainProvenance','seedInputFiles','sparkBackgroundProfiler','adaptiveFlightRadius')
reference=data['runs'][0]['result']['settings'] if data['runs'] else None
for i in range(len(data['runs']),6):
    role=order[i];pair=i//2+1;log=P/f'pair-{pair}-{role}.log'
    assert not log.exists(),log
    print('START',pair,role,flush=True)
    with log.open('xb') as f:rc=subprocess.run([sys.executable,'-X','utf8',str(OLD/'launch.py'),role,str(jars[role])],env=env,stdout=f,stderr=subprocess.STDOUT).returncode
    assert rc==0,(log,rc)
    run=Path(log.read_text(encoding='utf8').splitlines()[0].strip())
    score=analyze.read(run,formal=True)
    settings=score['settings'];reference=reference or settings
    assert all(settings[k]==reference[k] for k in equal),{k:(reference[k],settings[k]) for k in equal if settings[k]!=reference[k]}
    assert settings['jarSha256'].lower()==sha(jars[role]).lower()
    assert settings['probe']==sha(probe)
    frames=list(csv.DictReader((run/'frames.csv').open()))[1:]
    for key,phases in [('overall',analyze.PHASES),('low',('low1','low2'))]:
        a=[float(r['frameMs']) for r in frames if r['phase'] in phases]
        score[key]['avgFps']=1000/statistics.mean(a)
    score['renderWitness']=(run/'render-witness.txt').read_text()
    data['runs'].append(dict(pair=pair,role=role,result=score));save(data)
    print('END',pair,role,'fps',score['overall']['avgFps'],'low',score['overall']['fps1pctLow'],'lowAltitudeLow',score['low']['fps1pctLow'],'>50',score['overall']['over50'],flush=True)
