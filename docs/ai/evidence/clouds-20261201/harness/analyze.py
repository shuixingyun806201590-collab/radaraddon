import csv,json,math,sys,statistics,re
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parent.parent/'transition-1130'))
from score import frames_summary,tick_summary
release_pair='--release-pair' in sys.argv
folders=[a for a in sys.argv[1:] if a!='--release-pair']
results=[]
paired=None
for folder in folders:
 p=Path(folder);settings=json.loads((p/'settings.json').read_text(encoding='utf8'))
 assert settings['cloudPhotos']=='false','Screenshot/motion evidence is not a performance run'
 assert settings['jfr']=='off' and settings.get('diagnostics','none')=='none','Diagnostic capture is not a clean performance run'
 identity={k:settings[k] for k in ('probe','jarSha256','templateSha256','planeSha256','heapMB','jfr','viewDistance','distant','optionsSha256','dhConfigSha256','riderConfigSha256','renderWidth','renderHeight','sparkBackgroundProfiler')}
 profile=settings.get('gcProfile','production')
 if release_pair:
  assert profile==('production' if settings['cloudDisabled']=='true' else 'fixed-3x3'),'Release comparison has explicit role-specific GC profiles'
 else:identity['gcProfile']=profile
 if paired is None:paired=identity
 else:assert identity==paired,'Mismatched A/B settings or binaries'
 ticks=list(csv.DictReader((p/'ticks.csv').open()));frames=list(csv.DictReader((p/'frames.csv').open()))
 measured=[r for r in ticks if r['phase'] not in ('approach','ended')]
 selected=[r for r in frames[1:] if r['phase'] not in ('approach','ended')]
 assert selected and all(r['thirdPersonMounted']=='1' for r in selected)
 durations=[float(r['frameMs']) for r in selected]
 gaps=[(int(b['startNano'])-int(a['startNano']))/1e6 for a,b in zip(measured,measured[1:])]
 work=[(int(r['endNano'])-int(r['startNano']))/1e6 for r in measured]
 row=dict(run=str(p),comparisonMode='clouds-plus-gc' if release_pair else 'cloud-only',clouds=settings['cloudDisabled']=='false',photos=settings['cloudPhotos']=='true',resolution=[settings['renderWidth'],settings['renderHeight']],frames=frames_summary(durations),server=tick_summary(work,gaps),settings=settings,session=(p/'session.txt').read_text(),cloudState=(p/'cloud-state.txt').read_text() if (p/'cloud-state.txt').exists() else 'missing')
 row['routeQualified']='ROUTE_QUALIFIED=True' in (p/'summary.txt').read_text()
 assert 'glError=0' in row['cloudState'],'Cloud state capture reports a GL error'
 if row['clouds']:
  assert 'active=true' in row['cloudState'] and int(re.search(r'frames=(\d+)',row['cloudState'])[1])>=1000,'Clouds did not remain active during the measured route'
 row['height']=[min(float(r['y']) for r in measured),max(float(r['y']) for r in measured)]
 row['phases']={ph:frames_summary([float(r['frameMs']) for r in selected if r['phase']==ph]) for ph in sorted(set(r['phase'] for r in selected))}
 results.append(row)
 print(p.name,'clouds',row['clouds'],'photos',row['photos'],'low',row['frames']['fps1pctLow'],'p95',row['frames']['p95Ms'],'max',row['frames']['worstMs'],'>50',row['frames']['thresholdsMs']['50.0']['count'],'TPS',row['server']['tps'],'route',row['routeQualified'])
Path(__file__).with_name('comparison.json').write_text(json.dumps(results,indent=2),encoding='utf8')
