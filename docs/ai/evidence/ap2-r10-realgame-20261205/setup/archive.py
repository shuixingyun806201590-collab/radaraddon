from pathlib import Path
import json,gzip,hashlib,re
P=Path(__file__).resolve().parent;B=P.parent;R=Path('D:/CodexBuilds/radar-claude-1202');E=R/'docs/ai/evidence/ap2-r10-realgame-20261205';E.mkdir(parents=True,exist_ok=True);(E/'.gitattributes').write_bytes(b'* -text\n')
m={'source':'8ce9a4fd0cf2','files':[]}
def put(src,name):
 raw=src.read_bytes()
 if src.suffix not in ['.png','.jfr']:
  for pat in [rb'gh[pousr]_[A-Za-z0-9]{30,}',rb'github_pat_[A-Za-z0-9_]{30,}',rb'-----BEGIN (?:RSA |OPENSSH |EC )?PRIVATE KEY-----',rb'(?i)accessToken[\s"=:]+[A-Za-z0-9_-]{16,}']:assert not re.search(pat,raw),name
 gz=len(raw)>20000 and src.suffix!='.png';data=gzip.compress(raw,mtime=0) if gz else raw;name+=('.gz' if gz else '');out=E/name;out.parent.mkdir(parents=True,exist_ok=True);out.write_bytes(data);m['files'].append({'archive':name,'rawSha256':hashlib.sha256(raw).hexdigest(),'sha256':hashlib.sha256(data).hexdigest(),'gzip':gz,'bytes':len(data)})
runs={l:Path(json.loads((P/(l+'-result.json')).read_text())['run']) for l in ['A1','B1','B2','A2','A3','B3']}
visual=Path((P/'visual-launch.log').read_text(encoding='utf-8-sig').strip());assert (visual/'session.txt').read_text().startswith('result=END');runs['visual']=visual
names=['session.txt','settings.json','input-check.json','jvm.txt','mods.txt','process-exit.json','cleanup-receipt.json','exit-threads.txt','frames.csv','ticks.csv','whole-frame.csv','whole-scopes.csv','whole-frame.jfr','whole-summary.txt','whole-stacks.txt','chunk-client.csv','chunk-server.csv','dh-waits.tsv','dh-jfr.tsv','slow-segments.json','console.log','game/logs/latest.log','game/bench-gc.log','game/bench-safepoint.log','game/config/DistantHorizons.toml','game/options.txt','game/config/immediatelyfast.json','visual.csv','visual-dh.txt']
for l,run in runs.items():
 for n in names:
  if (run/n).is_file():put(run/n,l+'/'+n)
 if l=='visual':
  for f in run.glob('*.png'):put(f,l+'/images/'+f.name)
for f in P.iterdir():
 if f.suffix in ['.py','.json','.log','.md']:put(f,'setup/'+f.name)
for name in ['compile.log','build.log','build-final.log']:put(B/'ap2-r10-source'/name,'build/'+name)
for f in [B/'route_run_ap2_r10.py',B/'dh-ab-1205/launch_ap2_r10.py',B/'dh-ab-1205/visual_launch_ap2_r10.py',B/'dh_ab_cleanup.py']:put(f,'setup/'+f.name)
old=json.loads((B/'terrain-r8-1205/formal-before.json').read_text());m['formalUnchanged']=all(hashlib.sha256(Path(f).read_bytes()).hexdigest()==h for f,h in old.items());assert m['formalUnchanged'];m['formalFiles']=old
(E/'manifest.json').write_text(json.dumps(m,ensure_ascii=False,indent=2)+'\n',encoding='utf-8');print(len(m['files']),sum(f['bytes'] for f in m['files'])/1048576,'MiB')
