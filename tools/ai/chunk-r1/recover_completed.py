"""Keep a complete END measurement after a documented post-save JVM shutdown hang.

This is not a retry, result filter, or a way to accept unfinished/failed measurements.
The normal frozen scorer and all setting/hash checks still apply.
"""
import hashlib
import json
import sys
from pathlib import Path
import analyze

root=Path(__file__).resolve().parent
run=Path(sys.argv[1]).resolve()
assert run.parent==root/'runs'
manifest=root/'series.json'
data=json.loads(manifest.read_text(encoding='utf8'))
for name,sha in data['files'].items():
    assert hashlib.sha256((root/name).read_bytes()).hexdigest()==sha,name
i=len(data['runs']);role=('base','candidate')[i%2];pair=i//2+1
assert (root/f'series-{pair}-{role}.log').read_text(encoding='utf8').splitlines()[0].strip()==str(run)
cleanup=json.loads((run/'external-cleanup.json').read_text(encoding='utf-8-sig'))
assert cleanup['action']=='Stop-Process after confirmed shutdown'
score=analyze.read(run,formal=True)
settings=score['settings'];ref=data['runs'][0]['result']['settings']
equal=('probe','templateSha256','planeSha256','heapMB','viewDistance','distant','modCount','optionsSha256','dhConfigSha256','riderConfigSha256','options','renderWidth','renderHeight','javaSha256','gcProfile','runtimeProfile','terrainProvenance','seedInputFiles','sparkBackgroundProfiler','adaptiveFlightRadius')
assert all(settings[k]==ref[k] for k in equal),{k:(ref[k],settings[k]) for k in equal if settings[k]!=ref[k]}
assert settings['jarSha256'].lower()==data['files']['baseline-179b4c7cc.jar' if role=='base' else 'candidate-b5815e93e.jar']
assert settings['probe'].lower()==data['files']['chunk-probe.jar']
data['runs'].append(dict(pair=pair,role=role,result=score,postMeasurementShutdown=cleanup))
manifest.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
print('Retained complete run',pair,role,run.name,'low',score['low']['fps1pctLow'],'landing',score['landing'])
