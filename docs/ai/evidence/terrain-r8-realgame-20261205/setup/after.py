from pathlib import Path
import time,json,subprocess,sys,os
P=Path(__file__).resolve().parent;D=P.parent/'dh-ab-1205'
while not (P/'B3-result.json').exists():
 if (P/'stop-after-current.request').exists():raise SystemExit('STOP')
 time.sleep(15)
while 'summary' not in json.loads((P/'B3-result.json').read_text()):time.sleep(5)
for label in ['A1','B1','B2','A2','A3','B3']:
 r=json.loads((P/(label+'-result.json')).read_text());assert 'summary' in r
print('PERFORMANCE_SIX_COMPLETE',flush=True)
subprocess.run([sys.executable,'-X','utf8',str(P/'diagnostic.py')],check=True)
env=os.environ.copy();env.update(DH_AB_JAR=str(D/'DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar'),DH_AB_SHA='e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2',DH_AB_VERSION='2.4.5-b')
log=P/'visual-launch.log';assert not log.exists()
with log.open('xb') as f:rc=subprocess.run([sys.executable,'-X','utf8',str(D/'visual_launch.py'),str(P/'early-warning-0.1.7.0.jar')],stdout=f,stderr=subprocess.STDOUT,env=env).returncode
run=next((Path(x) for x in log.read_text(encoding='utf8').splitlines() if x.startswith('D:') and 'runs' in x),None)
assert rc==0 and run and (run/'session.txt').read_text().startswith('result=END'),(rc,run)
(P/'visual.json').write_text(json.dumps(dict(run=str(run),exit=rc,perfAcceptance=False,baselineVisual=str(D/'Av-result.json')),indent=2));print('VISUAL_END',run,flush=True)

subprocess.run([sys.executable,"-X","utf8",str(P/"analyze_all.py")],check=True)
