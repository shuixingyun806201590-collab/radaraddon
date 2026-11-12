#!/usr/bin/env python3
"""CITY-33 (user 11-09 "城市会缓慢的修复 大概就是玩家离开之后 过了24小时就会修好（路面）被炸烂的房子会有脚手架装饰 48小时后就完全修好
拆除脚手架"): built towns mend themselves. Two parts:
 1. CityRepair, the rules (tools/ai/city-tests/CityRepairChecks.java): the clock (24 / 48 Minecraft hours of nobody near, a visit
    starts it again), ground or building, what goes back (only into an empty cell, only the town's own block or common ground),
    where scaffolding stands; mutants of the rules must fail;
 2. the game side (needs Forge: its source): CampaignCityRepair records a blast's blocks before they go, latches what is due before
    a visit restarts the clock, reads the town's journal off the server thread, writes only loaded chunks, takes down only its own
    scaffolding and before the houses go back; wired into the explosion handler, the city tick, the world save and the server stop.
Needs a JDK."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RULE = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/city/CityRepair.java'
CHECKS = ROOT / 'tools/ai/city-tests/CityRepairChecks.java'
CAMPAIGN = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
FAILS = []


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


# ---------------------------------------------------------------- 1. the rules
RULE_MUTANTS = {
    'no-quiet': ('long d = now - Math.max(quiet, t);', 'long d = now - t;', 'starts it again'),
    'no-held': ('        if (held < 4) return BUILDING;\n', '', 'lamp post'),
    'no-room': ('if (w.air(x + dx, k, z + dz) && !open(w, x + dx, k, z + dz)) return BUILDING;', '{}', 'party wall'),
    'never-outdoors': ('return open >= 3 ? GROUND : BUILDING;', 'return BUILDING;', 'balcony'),
    'leaves-cover': ('for (int k = y + 1; k <= y + COVER; k++) if (w.cover(x, k, z)) return false;', 'for (int k = y + 1; k <= y + COVER; k++) if (w.solid(x, k, z)) return false;', "tree's crown"),
    'cover-low': ('public static final int COVER = 10;', 'public static final int COVER = 3;', 'floor under the roof'),
    'players-given-back': ('        return ground;\n    }', '        return true;\n    }', "a player's own block"),
    'into-anything': ('        if (!empty) return false;\n', '', 'something stands there'),
    'through-holes': ('if (!w.air(x, k, z) || holes.contains(key(x, k, z)) || w.keep(x, k, z)) break;', 'if (!w.air(x, k, z) || w.keep(x, k, z)) break;', 'through a broken block'),
    'touching': ('if (Math.abs(o[0] - c[0]) <= 1 && Math.abs(o[1] - c[1]) <= 1) { close = true; break; }', '{}', 'touching cells'),
    'in-the-crater': ('if (!w.air(x, k, z) || holes.contains(key(x, k, z)) || w.keep(x, k, z)) break;', 'if (!w.air(x, k, z) || holes.contains(key(x, k, z))) break;', "crater still to go back"),
}


def rules(mutant=None):
    with tempfile.TemporaryDirectory(prefix='city-repair-') as tmp:
        tmp = Path(tmp)
        src = RULE.read_text(encoding='utf-8')
        if mutant:
            a, b, _ = RULE_MUTANTS[mutant]
            assert src.count(a) == 1, 'rule mutant ' + mutant + ': its pattern is stale'
            src = src.replace(a, b)
        q = tmp / 'src' / 'CityRepair.java'
        q.parent.mkdir()
        q.write_text(src, encoding='utf-8')
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', str(tmp / 'classes'), str(q), str(CHECKS)], capture_output=True, text=True)
        if c.returncode != 0:
            return c
        return subprocess.run(['java', '-cp', str(tmp / 'classes'), 'CityRepairChecks'], capture_output=True, text=True)


def rule_part():
    r = rules()
    out = r.stdout + r.stderr
    sys.stdout.write(''.join(l + '\n' for l in out.splitlines() if l.startswith(('FAIL', 'CityRepairChecks', 'error')) or '.java:' in l))
    check(r.returncode == 0 and 'failed=0' in out, 'CityRepair: the clock, ground or building, what goes back, scaffolding')
    for name, (_, _, what) in RULE_MUTANTS.items():
        m = rules(name)
        check(m.returncode != 0 and what in m.stdout, 'rule mutant caught: ' + name)


# ---------------------------------------------------------------- 2. the game side
def game_ok(rep, prot, cities, build):
    if 'CampaignCityRepair.explosion(l,blocks);' not in prot:
        return 'an explosion in a town is not recorded'
    i, j = prot.find('if(ex==null||!active(l))return;'), prot.find('CampaignCityRepair.explosion(l,blocks);')
    if i < 0 or j < i or prot.find('CampaignScars.noteBreak') > j:
        return 'the town is recorded before the fixtures are taken out of the blast, or with the campaign off'
    if 'if (enabled(d)) CampaignCityRepair.tick(l, cd, l.getGameTime());' not in cities:
        return 'the repair does not run from the city tick'
    if 'CampaignCityRepair.save(l);' not in cities or 'CampaignCityRepair.clear();' not in build:
        return 'the damage is not saved with the world, or not cleared when the server stops'
    body = rep[rep.find('private static void survey('):]
    body = body[:body.find('\n    }\n')]
    latch, reset = body.find('CityRepair.due(now, t.quiet, r.t)'), body.find('if (near(l, cd, k)) t.quiet = now;')
    if latch < 0 or reset < 0 or reset < latch:
        return 'a visit starts the clock again before what was due is latched (damage due would wait again)'
    if 'if (CampaignCitySiege.besieged(k)) return true;' not in rep or 'if (p.isSpectator()) continue;' not in rep:
        return 'a siege does not hold the repair, or a spectator does'
    if 'CompletableFuture.supplyAsync(() -> { CampaignRoadJournal f = new CampaignRoadJournal(file); f.load(l); return f; }, CampaignCityBuild.pool())' not in rep:
        return "a town's journal is not read off the server thread"
    if 'journal = CampaignCityBuild.adopt(k, got);' not in rep:
        return 'the journal read is not kept as the town\'s'
    if 'r.stage < CityRepair.MENDED && loadedAt(l, r.pos)) due.add(r);' not in rep:
        return 'a block in a chunk not loaded could be written'
    if rep.count('r.stage < CityRepair.MENDED && loadedAt(l, r.pos)) due.add(r);') != 2:
        return 'the buildings could be written in a chunk not loaded'
    if 'if (l.getBlockState(m).is(Blocks.SCAFFOLDING)) { l.setBlock(m, Blocks.AIR.defaultBlockState(), CampaignCityWork.FLAGS); counts[2]++; }' not in rep:
        return 'a block that is no longer the town\'s scaffolding could be taken down'
    if 'for (Scaffold f : t.scaffolds) if (f.due >= CityRepair.MENDED && loadedAt(l, f.pos)) return budget;' not in rep:
        return 'the houses could go back with the scaffolding still up'
    if 'if (s.is(Blocks.SCAFFOLDING) && t.scaffoldAt.remove(key))' not in rep:
        return 'its own scaffolding blown away would be recorded as damage to put back'
    if 'cd.state[k] == CampaignCityData.BUILT && !CampaignCityBuild.undoing(k)' not in rep:
        return 'a town not built, or being undone, could be recorded'
    if 'CityRepair.restore(r.state, j.placed.get(r.pos), empty, CityRepair.ground(id))' not in rep:
        return 'a block goes back without the journal\'s say'
    return None


GAME_MUTANTS = {
    'not-recorded': ('prot', '        CampaignCityRepair.explosion(l,blocks); // CITY-33: a town\'s broken blocks recorded; mended 24/48 h after everyone leaves\n', ''),
    'not-run': ('cities', '        if (enabled(d)) CampaignCityRepair.tick(l, cd, l.getGameTime());   // CITY-33: towns mend themselves once everyone has left\n', ''),
    'reset-first': ('rep', '            for (Rec r : t.recs) { byte d = (byte) CityRepair.due(now, t.quiet, r.t);', '            if (near(l, cd, k)) t.quiet = now;\n            for (Rec r : t.recs) { byte d = (byte) CityRepair.due(now, t.quiet, r.t);'),
    'siege-ignored': ('rep', '        if (CampaignCitySiege.besieged(k)) return true;\n', ''),
    'main-thread-read': ('rep', 'CompletableFuture.supplyAsync(() -> { CampaignRoadJournal f = new CampaignRoadJournal(file); f.load(l); return f; }, CampaignCityBuild.pool())', 'CompletableFuture.completedFuture(CampaignCityBuild.journal(l, k))'),
    'unloaded-ground': ('rep', 'if (r.kind == CityRepair.GROUND && r.due >= CityRepair.CREW && r.stage < CityRepair.MENDED && loadedAt(l, r.pos)) due.add(r);', 'if (r.kind == CityRepair.GROUND && r.due >= CityRepair.CREW && r.stage < CityRepair.MENDED) due.add(r);'),
    'anything-down': ('rep', 'if (l.getBlockState(m).is(Blocks.SCAFFOLDING)) { l.setBlock(m, Blocks.AIR.defaultBlockState(), CampaignCityWork.FLAGS); counts[2]++; }', '{ l.setBlock(m, Blocks.AIR.defaultBlockState(), CampaignCityWork.FLAGS); counts[2]++; }'),
    'houses-first': ('rep', '        for (Scaffold f : t.scaffolds) if (f.due >= CityRepair.MENDED && loadedAt(l, f.pos)) return budget;\n', ''),
    'own-scaffold-recorded': ('rep', 'if (s.is(Blocks.SCAFFOLDING) && t.scaffoldAt.remove(key))', 'if (false && t.scaffoldAt.remove(key))'),
    'undoing-recorded': ('rep', 'cd.state[k] == CampaignCityData.BUILT && !CampaignCityBuild.undoing(k)', 'cd.state[k] == CampaignCityData.BUILT'),
    'no-journal-say': ('rep', 'CityRepair.restore(r.state, j.placed.get(r.pos), empty, CityRepair.ground(id))', 'empty'),
}


def game_part():
    src = {'rep': (CAMPAIGN / 'CampaignCityRepair.java').read_text(encoding='utf-8'),
           'prot': (CAMPAIGN / 'CampaignProtection.java').read_text(encoding='utf-8'),
           'cities': (CAMPAIGN / 'CampaignCities.java').read_text(encoding='utf-8'),
           'build': (CAMPAIGN / 'CampaignCityBuild.java').read_text(encoding='utf-8')}
    why = game_ok(src['rep'], src['prot'], src['cities'], src['build'])
    check(why is None, 'CampaignCityRepair wired: ' + (why or 'recorded before the blast, latched before a visit, journal off the thread, loaded chunks only, own scaffolding down first'))
    for name, (which, a, b) in GAME_MUTANTS.items():
        assert a in src[which], 'game mutant ' + name + ': its pattern is stale'
        s = dict(src)
        s[which] = s[which].replace(a, b)
        check(game_ok(s['rep'], s['prot'], s['cities'], s['build']) is not None, 'game mutant caught: ' + name)


def main():
    game_part()
    rule_part()
    print('ALL PASS' if not FAILS else '%d FAILED' % len(FAILS))
    return 1 if FAILS else 0


if __name__ == '__main__':
    sys.exit(main())
