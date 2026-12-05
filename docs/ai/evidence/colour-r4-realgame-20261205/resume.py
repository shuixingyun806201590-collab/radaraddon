import subprocess,sys,json,datetime,hashlib
from pathlib import Path
B=Path(__file__).resolve().parent.parent
P=Path(__file__).resolve().parent/'resume-1205'
P.mkdir(exist_ok=True)
old=Path('D:/CodexBuilds/releases/0.1.7.0-20261203-render-e52c5761/early-warning-0.1.7.0.jar')
new=Path(sys.argv[1]).resolve()
jobs=[('base1',old),('new1',new),('new2',new),('base2',old),('base3',old),('new3',new)]
assert hashlib.sha256(old.read_bytes()).hexdigest()=='5672a17165ef6468ddf8fed70bc72db0da23fb1c500b5c4d5609f0afac80d21d'
records=[]
for label,jar in jobs:
 if (P/'stop-after-current.request').exists():print('STOP_REQUEST',flush=True);break
 log=P/(label+'-launch.log');print('START',label,datetime.datetime.now().isoformat(),flush=True)
 with log.open('wb') as f:
  rc=subprocess.run([sys.executable,'-X','utf8',str(B/'wholeframe/launch.py'),str(jar)],stdout=f,stderr=subprocess.STDOUT).returncode
 lines=log.read_text(encoding='utf8').splitlines()
 run=next((Path(x) for x in lines if x.startswith('D:') and 'runs' in x),None)
 assert rc==0 and run and (run/'session.txt').read_text().startswith('result=END'),(label,rc,run)
 assert json.loads((run/'game/config/immediatelyfast.json').read_text())['fast_buffer_upload'] is True
 with (run/'whole-analysis.txt').open('w') as f:subprocess.run([sys.executable,'-X','utf8',str(B/'colour-r4/render_retest_analysis.py'),str(run)],stdout=f,check=True)
 with (run/'retest-summary.txt').open('w') as f:subprocess.run([sys.executable,'-X','utf8',str(B/'colour-r4/render_retest_compare.py'),str(run)],stdout=f,check=True)
 data=json.loads((run/'retest-summary.json').read_text());records.append(dict(label=label,run=str(run),summary=data))
 (P/'results.json').write_text(json.dumps(records,indent=2))
 print('END',label,data['flight'],flush=True)
print('BATCH_FINISHED',len(records),flush=True)

if len(records)==6 and not (P/'stop-after-current.request').exists():
 print('START_DIAGNOSTIC',datetime.datetime.now().isoformat(),flush=True)
 with (P/'diagnostic-launch.log').open('wb') as f:
  rc=subprocess.run([sys.executable,'-X','utf8',str(B/'colour-r4/launch_memory.py'),str(new)],stdout=f,stderr=subprocess.STDOUT).returncode
 lines=(P/'diagnostic-launch.log').read_text(encoding='utf8').splitlines()
 run=next((Path(x) for x in lines if x.startswith('D:') and 'runs' in x),None)
 assert rc==0 and run and (run/'session.txt').read_text().startswith('result=END'),('diagnostic',rc,run)
 assert (run/'memory-pressure.jfr').is_file()
 (P/'diagnostic.json').write_text(json.dumps(dict(run=str(run),perfAcceptance=False,exit=rc),indent=2))
 print('DIAGNOSTIC_END',str(run),flush=True)
