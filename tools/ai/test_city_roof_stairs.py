#!/usr/bin/env python3
"""User 11-08 ("有个房子的屋顶有问题 台阶建反了"): roof stairs laid back to front. Three parts:
 1. the templates: tools/ai/city_kit.py lays the four roofs right (the barracks', the town hall's, the Speicher turret's, the clock
    tower's) and its gate reversed_roof_stairs finds such a roof (here: on those templates as made now, and on mutants laying them
    back to front as before);
 2. CityRoofStairs, the rule the game turns built roofs round by (tools/ai/city-tests/CityRoofChecks.java): small roofs right and
    back to front, what must stay (a chair, a turret ring, a doorstep, a street step, a valley between two houses), and every
    scene's whole plan with nothing to turn; mutants of the rule must fail;
 3. the game side (needs Forge: its source): CampaignCityRoofFix runs from the city tick, reads a town's journal off the server
    thread and keeps it as the town's own, turns only the town's untouched bottom stairs, records the turn in the journal.
Needs a JDK; part 2's plans take a few minutes."""
import importlib.util, os, random, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TOOLS = ROOT / 'tools/ai'
CITY = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/city'
CAMPAIGN = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
FAILS = []


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


# ---------------------------------------------------------------- 1. the templates and the kit's gate
def kit(src=None):
    sys.path.insert(0, str(TOOLS))
    path = TOOLS / 'city_kit.py'
    if src is not None:
        tmp = Path(tempfile.mkdtemp(prefix='city-kit-roof-')) / 'city_kit_mut.py'
        tmp.write_text(src, encoding='utf-8')
        path = tmp
    spec = importlib.util.spec_from_file_location('city_kit_roof_%d' % random.randrange(1 << 30), path)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


def roofs(m):
    """The four templates, a few of each (as the catalogue makes them, before their interiors)."""
    out = []
    for fn, kind in (('wood_barracks', 'navy'), ('town_hall', 'plaza'), ('speicher', 'harbour'), ('shipping_office', 'harbour')):
        for i in range(3):
            out.append(getattr(m, fn)(random.Random(7000 + i), kind))
    return out


KIT_MUTANTS = {
    'barracks-back-to-front': ("L.put(x, yy, z, stairs('deepslate_tiles', fac) if d < rz else full('deepslate_tiles'))",
                               "L.put(x, yy, z, stairs('deepslate_tiles', opposite(fac)) if d < rz else full('deepslate_tiles'))", 'wood_barracks'),
    'town-hall-back-to-front': ("L.put(x, yy, z, stairs('deepslate_tiles', fac))     # user 11-08",
                                "L.put(x, yy, z, stairs('deepslate_tiles', opposite(fac)))     # user 11-08", 'town_hall'),
    'turret-half-out': ("L.put(x, tt, z, stairs('copper', f))", "L.put(x, tt, z, stairs('copper', opposite(f) if z != 1 or x == cx else f))", 'speicher'),
    'clock-cap-out': ("L.put(x, t1 + 1, z, stairs('copper', f))", "L.put(x, t1 + 1, z, stairs('copper', opposite(f)))", 'shipping_office'),
}


def templates():
    src = (TOOLS / 'city_kit.py').read_text(encoding='utf-8')
    m = kit()
    bad = {L.name: len(m.reversed_roof_stairs(L)) for L in roofs(m) if m.reversed_roof_stairs(L)}
    check(not bad, 'the four roofs as made now: no stair back to front (%s)' % bad)
    check("bad.append('%s: %d roof stairs laid back to front" in src and 'rev = reversed_roof_stairs(L)' in src, 'the kit refuses templates with a roof back to front (validate)')
    for name, (a, b, who) in KIT_MUTANTS.items():
        assert src.count(a) == 1, 'kit mutant ' + name + ': its pattern is stale'
        mm = kit(src.replace(a, b))
        hit = [L.name for L in roofs(mm) if mm.reversed_roof_stairs(L)]
        check(who in hit, 'kit mutant caught: ' + name)


# ---------------------------------------------------------------- 2. the rule
RULE_MUTANTS = {
    'no-column': ('for (int k = y + 2; k <= y + COLUMN; k++) if (cover(b.id(x, k, z))) return null;', '', 'a chair under a ceiling'),
    'no-over': ('if (b.id(x, y + 1, z) != null) return null;', '', 'a turret ring'),
    'valley': ('if (back && over == null) return opposite(facing);', 'if (back && !course(over, fam)) return opposite(facing);', "the eave against the neighbour's wall"),
    'no-ridge': ('if (full(b.id(x - dx, y, z - dz), fam) && b.id(x + dx, y, z + dz) == null && course(b.id(x + dx, y - 1, z + dz), fam)) return opposite(facing);', '', "a cap's top ring"),
    'no-corner': ('return n == 1 && dx * ex + dz * ez < 0 ? opposite(facing) : null;', 'return null;', 'its corners too'),
    'corner-any': ('return n == 1 && dx * ex + dz * ez < 0 ? opposite(facing) : null;', 'return n == 1 ? opposite(facing) : null;', 'a hipped roof laid right'),
    'chains-cover': ('return id != null && !id.contains("chain")', 'return id != null && !id.contains("chainXX")', 'a chain or a lantern'),
}


def java(mutant=None, plans=False):
    with tempfile.TemporaryDirectory(prefix='city-roof-') as tmp:
        tmp = Path(tmp)
        files = []
        for p in sorted(CITY.glob('*.java')) + sorted((CAMPAIGN / 'rail').glob('*.java')):
            if mutant and p.name == 'CityRoofStairs.java':
                s = p.read_text(encoding='utf-8')
                assert RULE_MUTANTS[mutant][0] in s, 'rule mutant ' + mutant + ': its pattern is stale'
                q = tmp / 'src' / p.name
                q.parent.mkdir(exist_ok=True)
                q.write_text(s.replace(RULE_MUTANTS[mutant][0], RULE_MUTANTS[mutant][1]), encoding='utf-8')
                files.append(str(q))
            else:
                files.append(str(p))
        files += [str(p) for p in sorted((TOOLS / 'city-tests').glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', str(tmp / 'classes'), *files], capture_output=True, text=True)
        if c.returncode != 0:
            return c
        cp = str(tmp / 'classes') + os.pathsep + str(ROOT / 'src/main/resources')
        return subprocess.run(['java', '-Djava.awt.headless=true', '-cp', cp, 'CityRoofChecks', *(['plans'] if plans else [])],
                              capture_output=True, text=True, cwd=str(ROOT))


def rule():
    r = java(plans=True)
    out = r.stdout + r.stderr
    sys.stdout.write(''.join(l + '\n' for l in out.splitlines() if l.startswith(('FAIL', 'plans:', 'CityRoofChecks'))))
    check(r.returncode == 0 and 'failed=0' in out, 'CityRoofStairs: small roofs and every scene\'s whole plan')
    for name, (_, _, what) in RULE_MUTANTS.items():
        m = java(name)
        check(m.returncode != 0 and what in m.stdout, 'rule mutant caught: ' + name)


# ---------------------------------------------------------------- 3. the game side
def game_ok(fix, cities, build):
    if 'CampaignCityRoofFix.tick(l, cd, l.getGameTime())' not in cities:
        return 'the repair does not run from the city tick'
    if 'CampaignCityRoofFix.clear();' not in build or 'static CampaignRoadJournal adopt(int slot, CampaignRoadJournal read)' not in build:
        return 'the repair is not cleared with the cities, or a journal read off the thread is not kept as the town\'s'
    if 'CompletableFuture.supplyAsync(() -> { CampaignRoadJournal f = new CampaignRoadJournal(file); f.load(l); return f; }, CampaignCityBuild.pool())' not in fix:
        return 'a town\'s journal is not read off the server thread'
    if 'begin(CampaignCityBuild.adopt(slot, got));' not in fix:
        return 'the journal read is not adopted as the town\'s own (the turn would not be saved)'
    if 'if (l.getBlockState(p) != mine) continue;' not in fix or 'mine.getValue(StairBlock.HALF) != Half.BOTTOM' not in fix:
        return 'a stair someone changed, or a top-half one, could be turned'
    if 'j.placed.put(k, Block.getId(round));' not in fix or 'j.dirty = true;' not in fix:
        return 'the turn is not recorded in the journal (undo would leave the stair)'
    if 'cd.state[k] != CampaignCityData.BUILT' not in fix:
        return 'a town still being built could be gone over'
    if 'if (UNLOADED[0]) { waiting++; continue; }' not in fix:
        return 'a stair with a neighbour in an unloaded chunk is judged on what is missing'
    return None


GAME_MUTANTS = {
    'not-run': ('cities', '        if (enabled(d) && l.getGameTime() % 2 == 1) CampaignCityRoofFix.tick(l, cd, l.getGameTime());', ''),
    'main-thread-read': ('fix', 'CompletableFuture.supplyAsync(() -> { CampaignRoadJournal f = new CampaignRoadJournal(file); f.load(l); return f; }, CampaignCityBuild.pool())', 'CompletableFuture.completedFuture(CampaignCityBuild.journal(l, k))'),
    'not-adopted': ('fix', 'begin(CampaignCityBuild.adopt(slot, got));', 'begin(got);'),
    'someone-s': ('fix', 'if (l.getBlockState(p) != mine) continue;', ''),
    'journal-stale': ('fix', 'j.placed.put(k, Block.getId(round));', ''),
    'building-too': ('fix', 'if (cd.state[k] != CampaignCityData.BUILT || CampaignCityBuild.undoing(k) || CLEAN[k]) continue;', 'if (CampaignCityBuild.undoing(k) || CLEAN[k]) continue;'),
    'unloaded-judged': ('fix', 'if (UNLOADED[0]) { waiting++; continue; }', ''),
}


def game():
    src = {'fix': (CAMPAIGN / 'CampaignCityRoofFix.java').read_text(encoding='utf-8'),
           'cities': (CAMPAIGN / 'CampaignCities.java').read_text(encoding='utf-8'),
           'build': (CAMPAIGN / 'CampaignCityBuild.java').read_text(encoding='utf-8')}
    why = game_ok(src['fix'], src['cities'], src['build'])
    check(why is None, 'CampaignCityRoofFix wired: ' + (why or 'city tick, journal read off the thread and kept, untouched bottom stairs, journal updated'))
    for name, (which, a, b) in GAME_MUTANTS.items():
        assert a in src[which], 'game mutant ' + name + ': its pattern is stale'
        s = dict(src)
        s[which] = s[which].replace(a, b)
        check(game_ok(s['fix'], s['cities'], s['build']) is not None, 'game mutant caught: ' + name)


def main():
    templates()
    game()
    rule()
    print('ALL PASS' if not FAILS else '%d FAILED' % len(FAILS))
    return 1 if FAILS else 0


if __name__ == '__main__':
    sys.exit(main())
