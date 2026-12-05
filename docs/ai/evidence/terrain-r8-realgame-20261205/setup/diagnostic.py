from pathlib import Path
import json,subprocess,sys,os
P=Path(__file__).resolve().parent;D=P.parent/'dh-ab-1205'
env=os.environ.copy();env.update(DH_AB_JAR=str(D/'DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar'),DH_AB_SHA='e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2',DH_AB_VERSION='2.4.5-b')
log=P/'diagnostic-launch.log';assert not log.exists()
with log.open('xb') as f:rc=subprocess.run([sys.executable,'-X','utf8',str(P/'launch_memory.py'),str(P/'early-warning-0.1.7.0.jar')],stdout=f,stderr=subprocess.STDOUT,env=env).returncode
run=next((Path(x) for x in log.read_text(encoding='utf8').splitlines() if x.startswith('D:') and 'runs' in x),None)
assert rc==0 and run and (run/'session.txt').read_text().startswith('result=END') and (run/'memory-pressure.jfr').exists(),(rc,run)
(P/'diagnostic.json').write_text(json.dumps(dict(run=str(run),exit=rc,perfAcceptance=False),indent=2))
print('DIAGNOSTIC_END',run,flush=True)
