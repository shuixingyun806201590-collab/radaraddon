#!/usr/bin/env python3
"""N-1 node relocation checks (log 10-31: node 2 moved (-9447,7160) <-> (-9462,7040) every 14 s, 'no_site' each time).

Static wiring of the real sources, plus the ring search of CampaignRuntime.relocate replayed with the constants parsed from the
source: around the two logged sites only those two columns are usable, so the old search (no memory) ping-pongs and the new one
keeps away from failed sites. Mutations remove each piece of wiring and must be caught. Standard library only."""
import math, pathlib, re, sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
CAMPAIGN = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'


def sources():
    return {n: (CAMPAIGN / (n + '.java')).read_text(encoding='utf-8') for n in ('CampaignRuntime', 'CampaignBases', 'CampaignNode', 'CampaignNatural', 'CampaignRoadGround')}


def body(src, start, end):
    i = src.index(start)
    return src[i:src.index(end, i)]


def check(src):
    fails = []
    rt, bases = src['CampaignRuntime'], src['CampaignBases']
    reloc = body(rt, 'static void relocate(', '\n    }\n')
    usable = body(rt, 'private static boolean usable(', '\n    }\n')
    clear = body(bases, 'static boolean clearable(BlockState s){', '\n    }\n')
    if 'n.failedSites.addLast(' not in reloc: fails.append('relocate remembers the failed site')
    if 'nearFailed(n,x,z)' not in usable: fails.append('usable() keeps away from failed sites')
    if 'if(site!=null&&nearFailed(n,site.x,site.z))site=null;' not in reloc: fails.append('the zone-wide fallback never lands on a failed site')
    if 'cause' not in reloc.split('LOGGER.info', 1)[1].split(';', 1)[0]: fails.append('the move logs why the old site failed')
    if 'failedSites' not in src['CampaignNode'] or re.search(r'failedSites"', ''.join(src.values())): fails.append('failedSites is a transient field (not saved)')
    i, j = clear.find('CampaignNatural.'), clear.find('"minecraft".equals')
    if i < 0 or j < 0 or i > j: fails.append('clearable() knows modded natural blocks before the namespace rule')
    if clear.find('hasBlockEntity()') > i: fails.append('block entities stay a player\'s before the natural rule')
    if 'CampaignNatural.groundOrDeposit' not in src['CampaignRoadGround']: fails.append('roads and pads share one natural rule')
    # replay the ring search
    ring = re.search(r'double a=i\*Math\.PI/6\+ring\*([0-9.]+),x=n\.pos\.x\+Math\.cos\(a\)\*ring\*([0-9]+)', reloc)
    keep = re.search(r'FAILED_SITE_KEEP=([0-9.]+)', rt)
    if not ring or not keep: return fails + ['ring search / FAILED_SITE_KEEP not found']
    off, step, keep = float(ring.group(1)), float(ring.group(2)), float(keep.group(1))
    memory = 'nearFailed(n,x,z)' in usable
    sites = [(-9447.0, 7160.0), (-9462.0, 7040.0)]                       # the two logged sites: the only usable columns nearby
    def ok(x, z): return any(math.hypot(x - a, z - b) < 6 for a, b in sites)
    pos, failed, seen = sites[0], [], []
    for _ in range(6):
        failed.append(pos)
        nxt = None
        for r in range(1, 4):
            for i in range(12):
                a = i * math.pi / 6 + r * off
                x, z = pos[0] + math.cos(a) * r * step, pos[1] + math.sin(a) * r * step
                if memory and any(math.hypot(x - f[0], z - f[1]) < keep for f in failed): continue
                if ok(x, z): nxt = (math.floor(x), math.floor(z)); break
            if nxt: break
        if not nxt: break
        seen.append(nxt); pos = nxt
    back = sum(1 for k in range(2, len(seen)) if math.hypot(seen[k][0] - seen[k - 2][0], seen[k][1] - seen[k - 2][1]) < keep)
    if back: fails.append('replay of the 10-31 sites: the node went back to a failed site %d times (%s)' % (back, seen[:4]))
    return fails


MUTANTS = {
    'no memory in usable': ('CampaignRuntime', 'if(nearFailed(n,x,z))return false;', ''),
    'fallback unchecked': ('CampaignRuntime', 'if(site!=null&&nearFailed(n,site.x,site.z))site=null;', ''),
    'no site remembered': ('CampaignRuntime', 'n.failedSites.addLast(new double[]{n.pos.x,n.pos.z});', ''),
    'cause not logged': ('CampaignRuntime', 'n.id,why,cause,n.pos,site', 'n.id,why,"",n.pos,site'),
    'modded ground obstructs pads': ('CampaignBases', 'if(CampaignNatural.groundOrDeposit(s)||CampaignNatural.plant(s)||CampaignNatural.treeName(s))return true;', ''),
}


def main():
    src = sources()
    fails = check(src)
    for f in fails: print('FAIL', f)
    print(('PASS' if not fails else 'FAIL') + ' node relocation (%d gates)' % 9)
    caught = 0
    for name, (file, a, b) in MUTANTS.items():
        m = dict(src)
        if a not in m[file]: print('FAIL mutant text missing:', name); fails.append(name); continue
        m[file] = m[file].replace(a, b, 1)
        if check(m): caught += 1; print('PASS mutant caught:', name)
        else: print('FAIL mutant survived:', name); fails.append(name)
    print('mutants caught %d/%d' % (caught, len(MUTANTS)))
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
