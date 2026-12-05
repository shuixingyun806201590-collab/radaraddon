from pathlib import Path
import os,sys,subprocess,hashlib,json,datetime,time
P=Path(__file__).resolve().parent; B=P.parent
r4=Path('D:/CodexBuilds/releases/0.1.7.0-20261203-colour-r4-16d879e5/early-warning-0.1.7.0.jar')
labels=sys.argv[1:] or ['A1','B1','B2','A2','A3','B3']
for label in labels:
 if (P/'stop-after-current.request').exists():break
 ver='2.4.5-b' if label.startswith('A') else '3.2.0-b'
 dh=(P if label.startswith('A') else P/'verified')/f'DistantHorizons-{ver}-1.20.1-fabric-forge.jar'
 assert dh.is_file()
 sha=hashlib.sha256(dh.read_bytes()).hexdigest()
 if ver=='3.2.0-b':assert hashlib.sha512(dh.read_bytes()).hexdigest()=='1ecd2b58f026d09154b6d678ecea9452f22c8a9704f8dfb6cc7d64cf6b6f88118ba4284c7537f50107f34ee320dd2c6fc1adbbce2ef0e6a8d2db6783a60c5b93'
 env=os.environ.copy();env.update(DH_AB_JAR=str(dh),DH_AB_SHA=sha,DH_AB_VERSION=ver)
 log=P/(label+'-launch.log');assert not log.exists(),label
 print('START',label,datetime.datetime.now().isoformat(),flush=True)
 with log.open('xb') as f:rc=subprocess.run([sys.executable,'-X','utf8',str(P/('visual_launch.py' if label.endswith('v') else 'launch.py')),str(r4)],env=env,stdout=f,stderr=subprocess.STDOUT).returncode
 lines=log.read_text(encoding='utf8').splitlines();run=next((Path(x) for x in lines if x.startswith('D:') and 'runs' in x),None)
 record=dict(label=label,version=ver,dhSha=sha,exit=rc,run=str(run),time=datetime.datetime.now().isoformat())
 (P/(label+'-result.json')).write_text(json.dumps(record,indent=2),encoding='utf8')
 assert rc==0 and run and (run/'session.txt').read_text().startswith('result=END'),record
 for name in ['render_retest_analysis.py','render_retest_compare.py']:
  with (run/(name+'.log')).open('w') as f:subprocess.run([sys.executable,'-X','utf8',str(B/'colour-r4'/name),str(run)],stdout=f,check=True)
 record['summary']=json.loads((run/'retest-summary.json').read_text());(P/(label+'-result.json')).write_text(json.dumps(record,indent=2),encoding='utf8')
 print('END',label,record['summary']['flight'],flush=True)
print('REQUESTED_RUNS_FINISHED',flush=True)
