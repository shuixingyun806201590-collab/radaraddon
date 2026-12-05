from pathlib import Path
import json,tomllib,hashlib,sys
P=Path(__file__).resolve().parent
label=sys.argv[1];record=json.loads((P/(label+'-result.json')).read_text());run=Path(record['run']);meta=json.loads((run/'settings.json').read_text())
def flat(d,p=''):
 out={}
 for k,v in d.items():
  key=p+'.'+k if p else k
  if isinstance(v,dict):out.update(flat(v,key))
  else:out[key]=v
 return out
actual=flat(tomllib.loads((run/'game/config/DistantHorizons.toml').read_text(encoding='utf-8-sig')))
expected=json.loads((P/'config-migration-matched.json').read_text())['requestedSharedValues'] if label.startswith('B') else json.loads((P/'config-migration-diff.json').read_text())['old']
differences={k:{'expected':v,'actual':actual.get(k)} for k,v in expected.items() if k not in ['server.serverId','_version'] and actual.get(k)!=v}
checks={'label':label,'run':str(run),'dh':meta['dhVersion'],'expectedSettingsDifferences':differences,'R4Matches':meta['jarSha256']=='597c8e02c3243ed4a475a8927793dd5ec7c6d29f13c0dd9021e755ce366ab27b','renderDistance':meta['viewDistance'],'radius':actual.get('client.advanced.graphics.quality.lodChunkRenderDistanceRadius'),'threads':actual.get('common.multiThreading.numberOfThreads'),'worldSeed':meta['seed'],'probe':meta['probe'],'status':(run/'session.txt').read_text().splitlines()[0]}
checks['acceptedInput']=not differences and checks['R4Matches'] and checks['renderDistance']==13 and checks['radius']==64 and checks['threads']==4
(run/'input-check.json').write_text(json.dumps(checks,indent=2));print(json.dumps(checks,indent=2));sys.exit(0 if checks['acceptedInput'] else 2)
