from pathlib import Path
import os,sys,subprocess,hashlib,json,datetime,tomllib
P=Path(__file__).resolve().parent;B=P.parent;D=B/'dh-ab-1205'
base=P/'early-warning-0.1.7.0.jar'
candidate=P/'early-warning-0.1.7.0.jar'
expected=json.loads((D/'config-migration-diff.json').read_text())['old']
def flat(d,p=''):
 out={}
 for k,v in d.items():
  key=p+'.'+k if p else k
  if isinstance(v,dict):out.update(flat(v,key))
  else:out[key]=v
 return out
for label in (sys.argv[1:] or ['A1','B1','B2','A2','A3','B3']):
 if (P/'stop-after-current.request').exists():break
 jar=base if label.startswith('A') else candidate
 sha=hashlib.sha256(jar.read_bytes()).hexdigest()
 env=os.environ.copy();env['AP2_REUSE']='true' if label.startswith('B') else 'false';env.update(DH_AB_JAR=str(D/'DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar'),DH_AB_SHA='e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2',DH_AB_VERSION='2.4.5-b')
 log=P/(label+'-launch.log');assert not log.exists(),label
 print('START',label,datetime.datetime.now().isoformat(),sha,flush=True)
 with log.open('xb') as f:rc=subprocess.run([sys.executable,'-X','utf8',str(D/'launch_ap2_r10.py'),str(jar)],env=env,stdout=f,stderr=subprocess.STDOUT).returncode
 lines=log.read_text(encoding='utf8').splitlines();run=next((Path(x) for x in lines if x.startswith('D:') and 'runs' in x),None)
 rec=dict(label=label,version='R10-disabled' if label.startswith('A') else 'R10-enabled',dhVersion='2.4.5-b',jarSha=sha,exit=rc,run=str(run),time=datetime.datetime.now().isoformat())
 (P/(label+'-result.json')).write_text(json.dumps(rec,indent=2),encoding='utf8')
 assert rc==0 and run and (run/'session.txt').read_text().startswith('result=END'),rec
 if label.startswith('B'):
  assert 'AP2 scratch reuse active; bounded structure-density path' in (run/'console.log').read_text(encoding='utf8',errors='replace'), 'candidate did not confirm reuse'
 actual=flat(tomllib.loads((run/'game/config/DistantHorizons.toml').read_text(encoding='utf-8-sig')))
 diffs={k:[v,actual.get(k)] for k,v in expected.items() if k not in ['server.serverId','_version'] and actual.get(k)!=v}
 meta=json.loads((run/'settings.json').read_text());check=dict(label=label,expectedSettingsDifferences=diffs,jarMatches=meta['jarSha256']==sha,probe=meta['probe'],seed=meta['seed'],render=meta['viewDistance'],dh=meta['dhVersion'])
 check['acceptedInput']=not diffs and check['jarMatches'] and check['probe']=='7985d294c574df2a9df2d1ee57dcd305a939178abe4de21b0f358ef30ff8edf5' and check['seed']==742011 and check['render']==13 and check['dh']=='2.4.5-b'
 (run/'input-check.json').write_text(json.dumps(check,indent=2));assert check['acceptedInput'],check
 for name in ['render_retest_analysis.py','render_retest_compare.py']:
  with (run/(name+'.log')).open('w') as f:subprocess.run([sys.executable,'-X','utf8',str(B/'colour-r4'/name),str(run)],stdout=f,check=True)
 rec['summary']=json.loads((run/'retest-summary.json').read_text());(P/(label+'-result.json')).write_text(json.dumps(rec,indent=2),encoding='utf8')
 print('END',label,rec['summary']['flight'],flush=True)
print('REQUESTED_RUNS_FINISHED',flush=True)
