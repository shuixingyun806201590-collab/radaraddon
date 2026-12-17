#!/usr/bin/env python3
"""Tram overhead removal and legacy city journal safeguards. JDK 17, synthetic scenes."""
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
    'chain-back': ('blocks.replaceInPlace(pack(link.x(), link.y(), link.z()), index.get(AIR));', '', 'overhead chain remains'),
    'no-legacy': ('legacyTramLinks.add(link);', '', 'missing legacy wire coverage'),
}


def java(mutant=None):
    with tempfile.TemporaryDirectory(prefix='city-wires-') as tmp:
        tmp = Path(tmp)
        source = [str(ROOT / 'src/main/java'), str(TESTS)]
        if mutant:
            p = CITY / 'CityPlan.java'
            old, new, _ = RULE_MUTANTS[mutant]
            s = p.read_text(encoding='utf-8')
            assert s.count(old) == 1, 'stale mutant ' + mutant
            q = tmp / 'src' / p.relative_to(ROOT / 'src/main/java')
            q.parent.mkdir(parents=True)
            q.write_text(s.replace(old, new), encoding='utf-8')
            source.insert(0, str(tmp / 'src'))
        c = subprocess.run(['javac', '-proc:none', '-encoding', 'UTF-8', '-sourcepath', os.pathsep.join(source),
                            '-d', str(tmp / 'classes'), str(TESTS / 'CityTramWireChecks.java')], capture_output=True, text=True)
        if c.returncode != 0:
            raise RuntimeError(c.stderr)
        cp = str(tmp / 'classes') + os.pathsep + str(ROOT / 'src/main/resources')
        return subprocess.run(['java', '-Xss16m', '-Xmx2200m', '-XX:ActiveProcessorCount=3', '-XX:+UseSerialGC', '-Djava.awt.headless=true', '-cp', cp, 'CityTramWireChecks'], capture_output=True, text=True, cwd=str(ROOT))


def rule():
    r = java()
    out = r.stdout + r.stderr
    sys.stdout.write(''.join(l + '\n' for l in out.splitlines() if l.startswith(('FAIL', 'tram wires:', 'CityTramWireChecks'))))
    check(r.returncode == 0 and 'failed=0' in out, 'tram layout and legacy positions')
    for name, (_, _, what) in RULE_MUTANTS.items():
        m = java(name)
        check(m.returncode != 0 and what in m.stdout, 'rule mutant caught: ' + name)


def game_ok(fix, cities, build):
    if 'CampaignCityWireFix.tick(l, cd, l.getGameTime())' not in cities:
        return 'the repair does not run from the city tick'
    if 'CampaignCityWireFix.clear();' not in build:
        return 'the repair is not cleared with the cities'
    if 'finding = plan.thenApply(p -> p.legacyTramLinks);' not in fix or 'CampaignCityBuild.replan(cd, k)' not in fix:
        return 'legacy positions are not found from the town\'s plan made again off the server thread'
    if 'CompletableFuture.supplyAsync(() -> { CampaignRoadJournal f = new CampaignRoadJournal(file); f.load(l); return f; }, CampaignCityBuild.pool())' not in fix:
        return 'a town\'s journal is not read off the server thread'
    if 'begin(pending, CampaignCityBuild.adopt(slot, got));' not in fix:
        return 'the journal read is not adopted as the town\'s own (the change would not be saved)'
    if 'if (current != mine) continue;' not in fix or '!mine.is(Blocks.CHAIN)' not in fix:
        return 'a block someone changed, or one that is no chain, could be taken down'
    if 'if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) { waiting.add(w); continue; }' not in fix:
        return 'a link in an unloaded chunk is written'
    if not all(g in fix for g in ('j.placed.containsKey(k)', 'BlockStateProperties.WATERLOGGED',
                                  'BlockStateProperties.AXIS', 'w.alongX()', 'if (!current.isAir())')):
        return 'journal ownership, dry chain, direction or destroyed-link guard missing'
    if 'j.placed.put(k, Block.getId(AIR));' not in fix or 'j.dirty = true;' not in fix:
        return 'the change is not recorded in the journal (undo and the repair would put the wire back)'
    if 'cd.state[k] != CampaignCityData.BUILT' not in fix:
        return 'a town still being built could be gone over'
    return None


GAME_MUTANTS = {
    'wrong-axis': ('fix', 'w.alongX()', 'true'),
    'no-owner': ('fix', 'j.placed.containsKey(k)', 'true'),
    'waterlogged': ('fix', 'mine.getValue(BlockStateProperties.WATERLOGGED)', 'false'),
    'not-run': ('cities', '        if (enabled(d) && l.getGameTime() % 4 == 2) CampaignCityWireFix.tick(l, cd, l.getGameTime());   // Retire legacy overhead tram chains', ''),
    'main-thread-find': ('fix', 'finding = plan.thenApply(p -> p.legacyTramLinks);', 'finding = CompletableFuture.completedFuture(plan.join().legacyTramLinks);'),
    'main-thread-read': ('fix', 'CompletableFuture.supplyAsync(() -> { CampaignRoadJournal f = new CampaignRoadJournal(file); f.load(l); return f; }, CampaignCityBuild.pool())', 'CompletableFuture.completedFuture(CampaignCityBuild.journal(l, slot))'),
    'not-adopted': ('fix', 'begin(pending, CampaignCityBuild.adopt(slot, got));', 'begin(pending, got);'),
    'someone-s': ('fix', 'if (current != mine) continue;', ''),
    'unloaded-written': ('fix', 'if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) { waiting.add(w); continue; }', ''),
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
