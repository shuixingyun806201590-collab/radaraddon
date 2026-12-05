from pathlib import Path
import json,subprocess,sys,statistics,hashlib
P=Path(__file__).resolve().parent;B=P.parent
sys.path.insert(0,str(B/'terrain-waits-r9-tools'))
import flight,summarize
results={}
for label in ['A1','B1','A2','B2','A3','B3']:
 rec=json.loads((P/(label+'-result.json')).read_text());run=Path(rec['run']);meta=json.loads((run/'settings.json').read_text())
 assert (run/'session.txt').read_text().startswith('result=END')
 assert json.loads((run/'input-check.json').read_text())['acceptedInput']
 assert ('-Dradar.perf.ap2Reuse='+str(label.startswith('B')).lower()) in (run/'jvm.txt').read_text()
 confirmed=b'AP2 scratch reuse active; bounded structure-density path' in (run/'console.log').read_bytes()
 assert confirmed==label.startswith('B')
 with (run/'r10-jfr-reader.log').open('w') as f:subprocess.run([meta['javaExe'],str(B/'dh-ab-1205/DhAbJfr.java'),str(run)],stdout=f,stderr=subprocess.STDOUT,check=True)
 results[label]={'run':str(run),'flight':rec['summary']['flight'],'acceleration':summarize.acceleration(run/'whole-frame.csv'),'terrain':flight.terrain_counts(run/'chunk-client.csv'),'waits':flight.wait_overlaps(run/'dh-waits.tsv',run/'slow-segments.json'),'exit':json.loads((run/'process-exit.json').read_text()),'reuseConfirmed':confirmed}
 print(label,results[label]['flight'],flush=True)
(P/'comparison.json').write_text(json.dumps(results,ensure_ascii=False,indent=2))
for l,d in results.items():print(l,'acceleration',d['acceleration'],'recovery',d['terrain']['landingRecovery'],'stallCount',d['waits']['measuredZAllocationStallCount'],'threadMs',d['waits']['measuredZAllocationStallThreadMs'])
