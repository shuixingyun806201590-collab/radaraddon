from pathlib import Path
import subprocess,sys,json,time
P=Path(__file__).resolve().parent;labels=['A1','B1r','B2','A2','A3','B3'];done=[];start=time.time()
java='C:/Users/3k9s/AppData/Roaming/.minecraft/runtime/java-runtime-delta/bin/java.exe'
while len(done)<len(labels):
 if time.time()-start>3900:raise RuntimeError('analysis monitor timeout; no process termination')
 for label in labels:
  f=P/(label+'-result.json')
  if label in done or not f.exists():continue
  try:r=json.loads(f.read_text())
  except json.JSONDecodeError:continue
  if 'summary' not in r:continue
  run=Path(r['run'])
  with (P/(label+'-analysis.log')).open('w') as log:
   rc=subprocess.run([sys.executable,'-X','utf8',str(P/'verify_run.py'),label],stdout=log,stderr=subprocess.STDOUT).returncode
   if rc:
    (P/'stop-after-current.request').write_text('Effective inputs mismatch '+label);raise RuntimeError('input mismatch '+label)
   if not (run/'dh-jfr.tsv').exists():subprocess.run([java,str(P/'DhAbJfr.java'),str(run)],stdout=log,stderr=subprocess.STDOUT,check=True)
  done.append(label);(P/'analysis-state.json').write_text(json.dumps(done));print('ANALYZED',label,flush=True)
  with (P/'comparison.log').open('w') as log:subprocess.run([sys.executable,'-X','utf8',str(P/'compare.py')],stdout=log,stderr=subprocess.STDOUT,check=True)
 time.sleep(10)
print('ALL_SIX_ANALYZED',flush=True)
