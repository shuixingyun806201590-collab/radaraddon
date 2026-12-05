from pathlib import Path
import json,gzip,hashlib,shutil
P=Path(__file__).resolve().parent;repo=Path('D:/CodexBuilds/radar-claude-1202');E=repo/'docs/ai/evidence/terrain-r8-realgame-20261205';E.mkdir(parents=True,exist_ok=True)
(E/'.gitattributes').write_bytes(b'* -text\n')
def sha(b):return hashlib.sha256(b).hexdigest()
m={'source':'00573178d18873bd1ccb704eb4d24f0d71cc4af8','baselineSource':'16d879e5f42bc18f574a6f418aeee0aa76371c99','validPerformance':['A1','B1','B2','A2','A3','B3'],'nonPerformance':['diagnostic','visual'],'files':[]}
def put(src,dest,compress=False):
 raw=src.read_bytes();rel=dest+('.gz' if compress else '');dst=E/rel;dst.parent.mkdir(parents=True,exist_ok=True);data=gzip.compress(raw,compresslevel=6,mtime=0) if compress else raw;dst.write_bytes(data);m['files'].append(dict(archive=rel,source=str(src),rawBytes=len(raw),rawSha256=sha(raw),bytes=len(data),sha256=sha(data),gzip=compress))
records={l:json.loads((P/(l+'-result.json')).read_text()) for l in m['validPerformance']}
for l in ['diagnostic','visual']:records[l]=json.loads((P/(l+'.json')).read_text())
for label,rec in records.items():
 run=Path(rec['run']);assert (run/'session.txt').read_text().startswith('result=END')
 if label in m['validPerformance']:assert json.loads((run/'input-check.json').read_text())['acceptedInput']
 record=P/(label+'-result.json' if label in m['validPerformance'] else label+'.json');put(record,label+'/result.json',record.stat().st_size>20000)
 names=['session.txt','settings.json','mods.txt','jvm.txt','whole-summary.txt','whole-stacks.txt','cloud-state.txt','render-witness.txt','retest-summary.json','whole-frame-rates.json','whole-scope-analysis.json','whole-analysis.json','slow-segments.json','input-check.json','visual.csv','visual-dh.txt','process-exit.json','cleanup-receipt.json','exit-threads.txt','cleanup-error.txt','dh-jfr.tsv','dh-waits.tsv','frames.csv','ticks.csv','whole-frame.csv','whole-scopes.csv','whole-frame.jfr','memory-pressure.jfr','chunk-client.csv','chunk-server.csv','console.log','game/logs/latest.log','game/bench-gc.log','game/bench-safepoint.log','game/config/DistantHorizons.toml','game/options.txt','game/config/immediatelyfast.json','measured-cpu-stacks.tsv','measured-path-samples.tsv','measured-thread-samples.tsv']
 for name in names:
  f=run/name
  if f.is_file():put(f,label+'/'+name,f.stat().st_size>20000 or f.suffix=='.jfr')
 for f in run.glob('*.png'):put(f,label+'/images/'+f.name)
for f in P.iterdir():
 if f.is_file() and f.suffix in ['.py','.java','.json','.csv','.md','.log'] and not f.name.endswith('-launch.log') and not f.name.endswith('-result.json'):put(f,'setup/'+f.name,f.stat().st_size>20000)
for directory in ['diagnostic-export','diagnostic-measured']:
 for f in (P/directory).iterdir():
  if f.is_file():put(f,directory+'/'+f.name,f.stat().st_size>20000)
for f in [P.parent/'route_run_memory_r8.py',P.parent/'route_run_dh_ab.py',P.parent/'dh_ab_cleanup.py',P.parent/'dh-ab-1205/launch.py',P.parent/'dh-ab-1205/visual_launch.py',P.parent/'dh-ab-1205/DhAbJfr.java',P.parent/'colour-r4/render_retest_analysis.py',P.parent/'colour-r4/render_retest_compare.py']:
 put(f,'setup/shared/'+f.name)
for f in [repo/'tools/ai/memory_pressure/MemoryPressureRead.java',repo/'tools/ai/memory_pressure/memory-pressure.jfc']:put(f,'setup/shared/'+f.name)
baseline=Path(json.loads((P.parent/'dh-ab-1205/Av-result.json').read_text())['run'])
for name in ['settings.json','visual.csv','visual-dh.txt','session.txt']:
 put(baseline/name,'baseline-visual/'+name,(baseline/name).stat().st_size>20000)
for name in ['phase-3.png','phase-4.png','landing-240.png','landing-950.png']:put(baseline/name,'baseline-visual/images/'+name)
old=json.loads((P/'formal-before.json').read_text());now={f:sha(Path(f).read_bytes()) for f in old};assert now==old;m['formalUnchanged']=True;m['formalFiles']=now
m['baselineVisualReference']='98747da2217e3e4853a44137650a18ba73b607f0:docs/ai/evidence/dh-version-ab-20261205/Av'
(E/'manifest.json').write_bytes((json.dumps(m,indent=2,ensure_ascii=False)+'\n').encode())
for f in m['files']:
 data=(E/f['archive']).read_bytes();assert sha(data)==f['sha256'];assert sha(gzip.decompress(data) if f['gzip'] else data)==f['rawSha256']
print('ARCHIVED',len(m['files']),sum(f['bytes'] for f in m['files'])/1048576,'MiB')
