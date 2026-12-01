"""Before/after candidate bundle: old clouds + original GC vs volume clouds + explicit 3+3 GC.
The combined result is not attributed to the cloud shader alone. No profiling or screenshots.
"""
import os,sys,subprocess,json,hashlib
from pathlib import Path
p=Path(__file__).resolve().parent;jar=Path(sys.argv[1]).resolve()
receipts=[]; probe=hashlib.sha256((p/'cloud-probe.jar').read_bytes()).hexdigest()
sha=hashlib.sha256(jar.read_bytes()).hexdigest(); name='release-'+jar.stem
for i in range(3):
 for disabled in ([True,False] if i%2==0 else [False,True]):
  role='base' if disabled else 'candidate'; label=f'{role}-{i+1}'
  env=os.environ.copy()
  for key in ('CLOUD_GC_FIXED','HAIHOU_TIMING_COMPANION','HAIHOU_TIMING_SHA'):env.pop(key,None)
  env.update(CLOUD_DISABLED=str(disabled).lower(),CLOUD_PHOTOS='false',CLOUD_WIDTH='1600',CLOUD_HEIGHT='900',CLOUD_DIAGNOSTICS='none',CLOUD_SAFEPOINT_TRACE='0',CLOUD_GC_DETAIL='0',CLOUD_GC_PROFILE='production' if disabled else 'fixed-3x3')
  log=p/f'{name}-{label}.txt'
  with log.open('x',encoding='utf8') as f:
   result=subprocess.run([sys.executable,'-X','utf8',str(p/'launch.py'),role,str(jar)],env=env,stdout=f,stderr=subprocess.STDOUT)
  lines=log.read_text(encoding='utf8').splitlines();run=Path(lines[0])
  assert result.returncode==0,(label,result.returncode,lines)
  assert (run/'session.txt').read_text().startswith('result=END'),run
  assert 'ROUTE_QUALIFIED=True' in (run/'summary.txt').read_text(),run
  settings=json.loads((run/'settings.json').read_text(encoding='utf8'))
  assert settings['probe']==probe and settings['jarSha256']==sha
  receipts.append(str(run));(p/f'{name}-runs.json').write_text(json.dumps(receipts,indent=2),encoding='utf8')
  subprocess.run([sys.executable,'-X','utf8',str(p/'analyze.py'),'--release-pair',*receipts],check=True)
  (p/f'comparison-{name}.json').write_bytes((p/'comparison.json').read_bytes())
  print('QUALIFIED',label,run,flush=True)
