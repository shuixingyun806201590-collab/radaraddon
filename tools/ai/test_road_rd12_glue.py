#!/usr/bin/env python3
"""RD-12 (user 11-09 road screenshots) game-side glue, checked in the source (it needs Forge); the planner's side is in
tools/ai/road_checks.py (city-gate-pin, ferry-strait, near-shore, island; mutations nav-full-only, ferry-gaps-all, no-gate-pin):
 1. a town's own way in reaches the road planner with the level its main street begins at (ey + 1: the first free block over it);
 2. a town is not sited over a road already begun (CampaignCities.avoid takes the started edges' lines).
Mutants must fail."""
import sys
from pathlib import Path

C = Path(__file__).resolve().parents[2] / 'src/main/java/com/yourname/radaraddon/campaign'
FAILS = []


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def ok(roads, cities):
    if 'RoadNodeAccess.GATE, cities.ey[s] + 1});' not in roads:
        return 'the gate does not carry the street level'
    body = cities[cities.find('static List<double[]> avoid('):]
    body = body[:body.find('\n    }\n')]
    if 'roads(CampaignRoadData.get(l).graphs[zone], out);' not in body:
        return 'town siting does not keep clear of roads'
    fn = cities[cities.find('static void roads(com.yourname.radaraddon.campaign.road.RoadGraph g, List<double[]> out)'):]
    if '!com.yourname.radaraddon.campaign.road.RoadVerifier.started(e)' not in fn[:1500] or 'out.add(new double[]{e.px[i], e.pz[i], ROAD_CLEAR});' not in fn[:1500]:
        return 'the roads kept clear of are not the begun ones, along their line'
    return None


MUTANTS = {
    'gate-no-level': ('roads', 'RoadNodeAccess.GATE, cities.ey[s] + 1});', 'RoadNodeAccess.GATE});'),
    'siting-ignores-roads': ('cities', '        roads(CampaignRoadData.get(l).graphs[zone], out);\n', ''),
    'one-disc': ('cities', 'out.add(new double[]{e.px[i], e.pz[i], ROAD_CLEAR});', 'break;'),
}


def main():
    src = {'roads': (C / 'CampaignRoads.java').read_text(encoding='utf-8'), 'cities': (C / 'CampaignCities.java').read_text(encoding='utf-8')}
    why = ok(src['roads'], src['cities'])
    check(why is None, 'RD-12 glue: ' + (why or 'the gate carries its street level; towns keep clear of begun roads'))
    for name, (which, a, b) in MUTANTS.items():
        assert a in src[which], 'mutant ' + name + ': its pattern is stale'
        s = dict(src)
        s[which] = s[which].replace(a, b)
        check(ok(s['roads'], s['cities']) is not None, 'mutant caught: ' + name)
    print('ALL PASS' if not FAILS else '%d FAILED' % len(FAILS))
    return 1 if FAILS else 0


if __name__ == '__main__':
    sys.exit(main())
