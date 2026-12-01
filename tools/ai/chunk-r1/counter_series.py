"""One serial, unscored functional batch. Never alters the frozen ten-run performance series."""
from pathlib import Path
import hashlib, json, os, subprocess, sys
from datetime import datetime
root=Path(__file__).resolve().parent
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
jars={'base':root/'baseline-179b4c7cc.jar','candidate':root/'candidate-b5815e93e.jar'}
files={p.name:sha(p) for p in [*jars.values(),root/'counter-probe.jar',root/'run.py',root/'launch.py']}
manifest=root/'counter-series.json'
data=json.loads(manifest.read_text()) if manifest.exists() else {'created':datetime.now().isoformat(),'files':files,'runs':[]}
assert files==data['files']
env=os.environ.copy()
for key in list(env):
    if key.startswith(('CLOUD_','CHUNK_','HAIHOU_','LOW30_')):env.pop(key)
env.update(CHUNK_PROBE=str(root/'counter-probe.jar'),CHUNK_GROUND_CASE='true',CHUNK_PHOTOS='true',CHUNK_SENTINEL='false',CLOUD_DISABLED='false',CLOUD_PHOTOS='false',CLOUD_DIAGNOSTICS='none',CLOUD_GC_PROFILE='production')
cases=[('candidate','candidate','true'),('base','base','false'),('off','candidate','false')]
for label,role,adaptive in cases[len(data['runs']):]:
    if (root/'STOP-COUNTERS').exists():raise SystemExit('Stopped between functional cases')
    env['CHUNK_ADAPTIVE']=adaptive
    log=root/f'counter-r3-{label}.log';assert not log.exists(),log
    print('START',label,datetime.now().isoformat(),flush=True)
    with log.open('xb') as out:
        result=subprocess.run([sys.executable,'-X','utf8',str(root/'launch.py'),role,str(jars[role])],env=env,stdout=out,stderr=subprocess.STDOUT)
    run=Path(log.read_text(encoding='utf8').splitlines()[0])
    assert (run/'session.txt').read_text().startswith('result=END'),run
    assert result.returncode==0 or (run/'external-cleanup.json').is_file(),(result.returncode,run)
    settings=json.loads((run/'settings.json').read_text())
    assert settings['probe']==files['counter-probe.jar'] and settings['adaptiveFlightRadius']==adaptive
    data['runs'].append({'label':label,'run':str(run),'settings':settings,'launchExit':result.returncode})
    manifest.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
    print('END',label,run.name,'scene completed; acceptance is separate',flush=True)
