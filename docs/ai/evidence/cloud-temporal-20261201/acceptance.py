"""Written before the high-resolution A/B runs; do not adjust after seeing scores."""
from pathlib import Path
import json,statistics
P=Path(__file__).resolve().parent
d=json.loads((P/'series.json').read_text());assert len(d['runs'])==4
g={role:[r['result'] for r in d['runs'] if r['role']==role] for role in ('base','candidate')}
def med(role,section,key):return statistics.median(r[section][key] for r in g[role])
checks={
 'bothPairsAverageFpsUpAtLeast5Percent':all(next(r['result']['overall']['avgFps'] for r in d['runs'] if r['pair']==p and r['role']=='candidate')>=next(r['result']['overall']['avgFps'] for r in d['runs'] if r['pair']==p and r['role']=='base')*1.05 for p in (1,2)),
 'onePercentLowNotMateriallyRegressed':med('candidate','overall','fps1pctLow')>=med('base','overall','fps1pctLow')*.98,
 'lowAltitudeNotMateriallyRegressed':med('candidate','low','fps1pctLow')>=med('base','low','fps1pctLow')*.98,
 'everyCandidateLowAtLeast30':all(r['overall']['fps1pctLow']>=30 and r['low']['fps1pctLow']>=30 for r in g['candidate']),
 'p99NotMateriallyRegressed':med('candidate','overall','p99Ms')<=med('base','overall','p99Ms')*1.03,
 'longFrameTotalNotMateriallyRegressed':sum(r['overall']['over50'] for r in g['candidate'])<=sum(r['overall']['over50'] for r in g['base'])*1.25+2,
 'tpsNotMateriallyRegressed':med('candidate','server','tps')>=med('base','server','tps')-.5 and all(r['server']['tps']>=19.5 for r in g['candidate']),
 'routeAndRender':all('midframe failures 0' in r['renderWitness'] and all(v for k,v in r['qualified'].items() if k!='warmupSeconds') for rs in g.values() for r in rs),
}
out=dict(passed=all(checks.values()),checks=checks,candidate=json.loads((P/'candidate.json').read_text()),scope='Two AB/BA real VS route pairs, actual 2560x1600, 13/68, no extra diagnostics')
(P/'acceptance.json').write_text(json.dumps(out,indent=2)+'\n');print(json.dumps(out,indent=2))
raise SystemExit(0 if out['passed'] else 1)
