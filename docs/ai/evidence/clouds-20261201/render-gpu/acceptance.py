"""Check the completed batch before touching the production pack."""
from pathlib import Path
import json,statistics
P=Path(__file__).resolve().parent
d=json.loads((P/'series.json').read_text())
assert len(d['runs'])==6,'All three complete pairs are required'
groups={role:[x['result'] for x in d['runs'] if x['role']==role] for role in ('base','candidate')}
assert all(len(v)==3 for v in groups.values())
def median(role,section,key):return statistics.median(r[section][key] for r in groups[role])
checks={
    'meanFpsImproved':median('candidate','overall','avgFps')>median('base','overall','avgFps'),
    'onePercentLowImproved':median('candidate','overall','fps1pctLow')>=median('base','overall','fps1pctLow')*1.03,
    'lowAltitudeNotRegressed':median('candidate','low','fps1pctLow')>=median('base','low','fps1pctLow'),
    'everyCandidateLowAtLeast30':all(r['overall']['fps1pctLow']>=30 and r['low']['fps1pctLow']>=30 for r in groups['candidate']),
    'longFramesNotRegressed':median('candidate','overall','over50')<=median('base','overall','over50'),
    'p99NotRegressed':median('candidate','overall','p99Ms')<=median('base','overall','p99Ms'),
    'tpsPreserved':all(r['server']['tps']>=19.5 for r in groups['candidate']),
    'renderAndRoutePassed':all('midframe failures 0' in r['renderWitness'] and all(v for k,v in r['qualified'].items() if k!='warmupSeconds') for r in groups['candidate']),
}
receipt=dict(passed=all(checks.values()),checks=checks,candidate=json.loads((P/'candidate.json').read_text()),scope='Three fixed 13/256 1600x900 route pairs; production DH=68 remains unchanged')
(P/'acceptance.json').write_text(json.dumps(receipt,indent=2)+'\n')
print(json.dumps(receipt,indent=2))
raise SystemExit(0 if receipt['passed'] else 1)
