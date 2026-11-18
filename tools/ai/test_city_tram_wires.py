#!/usr/bin/env python3
"""CITY-34 (user 11-12, the capital's square on the map: "电车的铁轨上放的电线莫名其妙在地标上悬空"): tram span wires hanging on nothing.
1. the rule (tools/ai/city-tests/CityTramWireChecks.java): CityTramWires finds the loose spans of a town planned as v39 - the
   capital's over its round square - and only span wires; a town planned now (v40, CityPlanner.spanHeld) has none. Rule mutants
   must fail it.
2. the game side (source checks, needs Forge to run): CampaignCityWireFix runs from the city tick, makes a built town's plan again off
   the server thread (CampaignCityBuild.replan) and finds its loose spans there too, reads its journal off the thread and keeps it as
   the town's, takes down only a chain the town placed and that is still as placed, in loaded chunks, and records it in the journal.
Needs a JDK; a few minutes."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CAMPAIGN = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
CITY = CAMPAIGN / 'city'
TESTS = ROOT / 'tools/ai/city-tests'
FAILS = []


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


RULE_MUTANTS = {
    # one mast is enough: a span reaching the square's rim from one side is let hang
    'one-mast': ('if (links.size() >= 3 && masts.size() < 2) out.addAll(links);', 'if (links.size() >= 3 && masts.size() < 1) out.addAll(links);', 'is found loose, whole'),
    # any chain over a street: the contact wires along the rails taken for loose spans
    'any-chain': ('return lev != null && y == lev + 8;', 'return lev != null && y >= lev + 7;', 'never a contact wire'),
    # the planner strings the span as before (v40 too)
    # (from v51 its loose links taken down at the end by the same rule: the mutant strings and leaves them as before v40)
    'planner-loose': ('private boolean spansAsBefore() { return p.version < 40 || p.mut(CityParams.MUT_LOOSE_SPAN); }', 'private boolean spansAsBefore() { return true; }', 'no span wire hangs on nothing'),
}


def java(mutant=None):
    with tempfile.TemporaryDirectory(prefix='city-wires-') as tmp:
        tmp = Path(tmp)
        files = []
        for p in sorted(CITY.glob('*.java')) + sorted((CAMPAIGN / 'rail').glob('*.java')):
            target = 'CityPlanner.java' if mutant == 'planner-loose' else 'CityTramWires.java'
            if mutant and p.name == target:
                s = p.read_text(encoding='utf-8')
                assert s.count(RULE_MUTANTS[mutant][0]) == 1, 'rule mutant ' + mutant + ': its pattern is stale'
                q = tmp / 'src' / p.name
                q.parent.mkdir(exist_ok=True)
                q.write_text(s.replace(RULE_MUTANTS[mutant][0], RULE_MUTANTS[mutant][1]), encoding='utf-8')
                files.append(str(q))
            else:
                files.append(str(p))
        files += [str(p) for p in sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', str(tmp / 'classes'), *files], capture_output=True, text=True)
        if c.returncode != 0:
            return c
        cp = str(tmp / 'classes') + os.pathsep + str(ROOT / 'src/main/resources')
        return subprocess.run(['java', '-Xss16m', '-Djava.awt.headless=true', '-cp', cp, 'CityTramWireChecks'], capture_output=True, text=True, cwd=str(ROOT))


def rule():
    r = java()
    out = r.stdout + r.stderr
    sys.stdout.write(''.join(l + '\n' for l in out.splitlines() if l.startswith(('FAIL', 'tram wires:', 'CityTramWireChecks'))))
    check(r.returncode == 0 and 'failed=0' in out, 'CityTramWires: the loose spans of a v39 town found, none in a town planned now')
    for name, (_, _, what) in RULE_MUTANTS.items():
        m = java(name)
        check(m.returncode != 0 and what in m.stdout, 'rule mutant caught: ' + name)


def game_ok(fix, cities, build):
    if 'CampaignCityWireFix.tick(l, cd, l.getGameTime())' not in cities:
        return 'the repair does not run from the city tick'
    if 'CampaignCityWireFix.clear();' not in build:
        return 'the repair is not cleared with the cities'
    if 'finding = plan.thenApplyAsync(CityTramWires::loose, CampaignCityBuild.pool());' not in fix or 'CampaignCityBuild.replan(cd, k)' not in fix:
        return 'the loose spans are not found from the town\'s plan made again off the server thread'
    if 'CompletableFuture.supplyAsync(() -> { CampaignRoadJournal f = new CampaignRoadJournal(file); f.load(l); return f; }, CampaignCityBuild.pool())' not in fix:
        return 'a town\'s journal is not read off the server thread'
    if 'begin(pending, CampaignCityBuild.adopt(slot, got));' not in fix:
        return 'the journal read is not adopted as the town\'s own (the change would not be saved)'
    if 'if (l.getBlockState(p) != mine) continue;' not in fix or '!(mine.getBlock() instanceof ChainBlock)' not in fix:
        return 'a block someone changed, or one that is no chain, could be taken down'
    if 'if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) { waiting++; continue; }' not in fix:
        return 'a link in an unloaded chunk is written'
    if 'j.placed.put(k, Block.getId(AIR));' not in fix or 'j.dirty = true;' not in fix:
        return 'the change is not recorded in the journal (undo and the repair would put the wire back)'
    if 'cd.state[k] != CampaignCityData.BUILT' not in fix:
        return 'a town still being built could be gone over'
    return None


GAME_MUTANTS = {
    'not-run': ('cities', '        if (enabled(d) && l.getGameTime() % 4 == 2) CampaignCityWireFix.tick(l, cd, l.getGameTime());   // CITY-34: tram span wires hanging on nothing', ''),
    'main-thread-find': ('fix', 'finding = plan.thenApplyAsync(CityTramWires::loose, CampaignCityBuild.pool());', 'finding = CompletableFuture.completedFuture(CityTramWires.loose(plan.join()));'),
    'main-thread-read': ('fix', 'CompletableFuture.supplyAsync(() -> { CampaignRoadJournal f = new CampaignRoadJournal(file); f.load(l); return f; }, CampaignCityBuild.pool())', 'CompletableFuture.completedFuture(CampaignCityBuild.journal(l, slot))'),
    'not-adopted': ('fix', 'begin(pending, CampaignCityBuild.adopt(slot, got));', 'begin(pending, got);'),
    'someone-s': ('fix', 'if (l.getBlockState(p) != mine) continue;', ''),
    'unloaded-written': ('fix', 'if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) { waiting++; continue; }', ''),
    'journal-stale': ('fix', 'j.placed.put(k, Block.getId(AIR));', ''),
    'building-too': ('fix', 'if (cd.state[k] != CampaignCityData.BUILT || CampaignCityBuild.undoing(k) || CLEAN[k]) continue;', 'if (CampaignCityBuild.undoing(k) || CLEAN[k]) continue;'),
    'not-cleared': ('build', 'CampaignCityWireFix.clear();', ''),
}


def game():
    src = {'fix': (CAMPAIGN / 'CampaignCityWireFix.java').read_text(encoding='utf-8'),
           'cities': (CAMPAIGN / 'CampaignCities.java').read_text(encoding='utf-8'),
           'build': (CAMPAIGN / 'CampaignCityBuild.java').read_text(encoding='utf-8')}
    why = game_ok(src['fix'], src['cities'], src['build'])
    check(why is None, 'CampaignCityWireFix wired: ' + (why or 'city tick, plan made again and spans found off the thread, journal read off the thread and kept, untouched chains in loaded chunks, journal updated'))
    for name, (which, a, b) in GAME_MUTANTS.items():
        assert a in src[which], 'game mutant ' + name + ': its pattern is stale'
        s = dict(src)
        s[which] = s[which].replace(a, b)
        check(game_ok(s['fix'], s['cities'], s['build']) is not None, 'game mutant caught: ' + name)


def main():
    game()
    rule()
    print('ALL PASS' if not FAILS else '%d FAILED' % len(FAILS))
    return 1 if FAILS else 0


if __name__ == '__main__':
    sys.exit(main())
