from pathlib import Path
import subprocess,sys,json,time
P=Path(__file__).resolve().parent;start=time.time();expected={'A1','B1r','B2','A2','A3','B3'}
while True:
 if time.time()-start>3600:raise RuntimeError('performance prerequisite incomplete; no visual game started')
 f=P/'analysis-state.json'
 if f.exists():
  try:done=set(json.loads(f.read_text()))
  except json.JSONDecodeError:done=set()
  if done==expected:break
 time.sleep(10)
print('PERFORMANCE_COMPLETE_START_VISUAL_ONLY',flush=True)
sys.exit(subprocess.run([sys.executable,'-X','utf8',str(P/'batch.py'),'Av','Bv']).returncode)
