from pathlib import Path
import json,gzip,hashlib,shutil
P=Path(__file__).resolve().parent;repo=Path('D:/CodexBuilds/radar-claude-1202');E=repo/'docs/ai/evidence/dh-version-ab-20261205';E.mkdir(parents=True,exist_ok=True)
(E/'.gitattributes').write_text('* -text\n',encoding='utf8')
manifest={'task':'DH 2.4.5-b versus 3.2.0-b, fixed R4','R4Sha256':'597c8e02c3243ed4a475a8927793dd5ec7c6d29f13c0dd9021e755ce366ab27b','R4Source':'16d879e5f42bc18f574a6f418aeee0aa76371c99','validPerformance':['A1','B1r','B2','A2','A3','B3'],'excluded':{'B1':'DH3.2 reset v3 config: 256 blocks/16 threads and quality mismatches'},'visualOnly':['Av','Bv'],'files':[]}
def sha(b):return hashlib.sha256(b).hexdigest()
def put(src,dest,compress=False):
 raw=src.read_bytes();rel=dest+('.gz' if compress else '');dst=E/rel;dst.parent.mkdir(parents=True,exist_ok=True);encoded=gzip.compress(raw,compresslevel=6,mtime=0) if compress else raw;dst.write_bytes(encoded)
 manifest['files'].append({'archive':rel,'source':str(src),'rawBytes':len(raw),'rawSha256':sha(raw),'bytes':len(encoded),'sha256':sha(encoded),'gzip':compress})
for label in ['A1','B1','B1r','B2','A2','A3','B3','Av','Bv']:
 record=P/(label+'-result.json')
 if not record.exists():continue
 r=json.loads(record.read_text());run=Path(r['run']);put(record,label+'/result.json')
 if label in manifest['validPerformance']:assert json.loads((run/'settings.json').read_text())['probe']=='7985d294c574df2a9df2d1ee57dcd305a939178abe4de21b0f358ef30ff8edf5'
 names=['session.txt','settings.json','mods.txt','jvm.txt','whole-summary.txt','whole-stacks.txt','cloud-state.txt','render-witness.txt','retest-summary.json','whole-frame-rates.json','whole-scope-analysis.json','whole-analysis.json','slow-segments.json','input-check.json','visual.csv','visual-dh.txt','process-exit.json','cleanup-receipt.json','exit-threads.txt','cleanup-error.txt','dh-jfr.tsv','dh-waits.tsv','frames.csv','ticks.csv','whole-frame.csv','whole-scopes.csv','whole-frame.jfr','chunk-client.csv','chunk-server.csv','console.log','game/logs/latest.log','game/bench-gc.log','game/bench-safepoint.log','game/config/DistantHorizons.toml','game/options.txt','game/config/immediatelyfast.json']
 for name in names:
  f=run/name
  if f.is_file():put(f,label+'/'+name,compress=f.stat().st_size>20000 or f.suffix=='.jfr')
 for f in run.glob('*.png'):put(f,label+'/images/'+f.name)
for name in ['stall-evidence.json','stall_evidence.py','report.py','archive.py','visual_after.py','formal-before.json','comparison.json','comparison.csv','config-migration-diff.json','config-migration-matched.json','DistantHorizons-3.2-matched.toml','launch.py','visual_launch.py','batch.py','verify_run.py','compare.py','DhAbJfr.java','DhAbVisual.java','build_visual.py','monitor_analysis.py']:
 put(P/name,'setup/'+name)
put(P.parent/'route_run_dh_ab.py','setup/route_run_dh_ab.py')
put(P.parent/'dh_ab_cleanup.py','setup/dh_ab_cleanup.py')
put(P/'B1r-exit-threads.txt','B1r/exit-threads.txt',True)
for name in ['render_retest_analysis.py','render_retest_compare.py']:put(P.parent/'colour-r4'/name,'setup/'+name)
put(P.parent/'wholeframe/whole-route-probe.jar','setup/whole-route-probe.jar',True)
put(P/'visual-probe.jar','setup/visual-probe.jar',True)
before=json.loads((P/'formal-before.json').read_text());after={f:sha(Path(f).read_bytes()) for f in before};assert before==after,'Formal files changed; investigate before claiming unchanged';manifest['formalUnchanged']=True;manifest['formalFiles']=after
(E/'manifest.json').write_text(json.dumps(manifest,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
for r in manifest['files']:
 raw=(E/r['archive']).read_bytes();assert sha(raw)==r['sha256'];assert sha(gzip.decompress(raw) if r['gzip'] else raw)==r['rawSha256']
print('ARCHIVED',len(manifest['files']),'files',sum(r['bytes'] for r in manifest['files'])/1048576,'MiB',E)
