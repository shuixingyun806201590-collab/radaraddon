"""ACM training pipeline: compile the REAL ai/acm (+ AcmGenome / AcmGenomes / AcmTierBook), ai/acm/maneuver and
ai/acm/train pure classes against the Minecraft stubs of test_acm_a1a2 and check:

  * genome defaults == the constants the brain used before (and a default genome flies identically to none);
  * bounds / mutation / crossover / seeded reproducibility / per-ship jitter;
  * fitness ordering (more kills better, never-engage and disengaging penalized, ammo waste penalized,
    early-kill fixed bonus / late-drag penalty, emptying the enemy rack, trying the new BFM cards,
    landing gun hits, and seed-picked opening range excluding the TAOV protect circle);
  * the training state machine (generation advance, ABORT retried and never counted, stop / pause / resume,
    run.json round trip, resumed run == uninterrupted run, export as rookie/veteran/ace tiers.json);
  * per-side genome mapping set / cleared, per-ship ACM switch, in-memory aggression override restored;
  * tiers.json priority world > jar > generated personas, and reload;
  * the offline pre-training tool (tools/ai/acm_train_offline.py) improves held-out fitness on a fixed seed;
  * source guards for the game-side wiring (BenchRunner, AcmTrainer, AcmCommands, FighterAirPilot, AcmPilot).
Mutation demos patch real sources in a temp tree; each must make its named check fail.

Usage: python3 tools/ai/test_acm_train.py [--no-demo] [--jdk <JDK 17>]
JDK: --jdk, then JAVA_HOME, then PATH (javac/java, with or without .exe).
"""
from __future__ import annotations

import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/ai'))
import test_acm_a1a2 as a12  # noqa: E402  (STUBS, PURE, STUBBED)
import acm_train_offline as offline  # noqa: E402

SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
ACM = SRC / 'ai/acm'
MAN = ACM / 'maneuver'
TRAIN = ACM / 'train'
BENCH = SRC / 'bench'
HARNESS = ROOT / 'tools/ai/acm/AcmTrainHarness.java'
TRAIN_PURE = ['AcmRng', 'AcmRoundResult', 'AcmFitness', 'AcmTrainRanges', 'AcmTrainModes', 'AcmTrainHall',
              'AcmPromotion', 'AcmEvolution', 'AcmTrainConfig', 'AcmTrainPlan', 'AcmTrainState', 'AcmTrainFiles']

failures: list[str] = []


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe (W1/EW-10 convention)."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17> or set JAVA_HOME')


def fail(msg: str):
    failures.append(msg)
    print('FAIL ' + msg)


def ok(msg: str):
    print('PASS ' + msg)


def read(p: Path) -> str:
    return p.read_text(encoding='utf-8')


def strip(text: str) -> str:
    text = re.sub(r'/\*.*?\*/', '', text, flags=re.S)
    return re.sub(r'//[^\n]*', '', text)


def tree(overrides: dict | None = None) -> dict:
    """{path under src/: text} of everything the harness compiles; overrides by file name."""
    overrides = overrides or {}
    out = dict(a12.STUBS)

    def add(rel: str, path: Path):
        out[rel] = overrides.get(path.name, read(path))

    for n in a12.PURE + a12.STUBBED:
        add(f'com/yourname/radaraddon/ai/acm/{n}.java', ACM / f'{n}.java')
    for p in sorted(MAN.glob('*.java')):
        add(f'com/yourname/radaraddon/ai/acm/maneuver/{p.name}', p)
    for n in TRAIN_PURE:
        add(f'com/yourname/radaraddon/ai/acm/train/{n}.java', TRAIN / f'{n}.java')
    out['AcmTrainHarness.java'] = read(HARNESS)
    return out


def run_harness(overrides: dict | None = None) -> subprocess.CompletedProcess:
    with tempfile.TemporaryDirectory() as d:
        tmp = Path(d)
        files = []
        for rel, text in tree(overrides).items():
            p = tmp / 'src' / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding='utf-8')
            files.append(str(p))
        out = tmp / 'out'
        out.mkdir()
        r = subprocess.run([tool('javac'), '-encoding', 'UTF-8', '--release', '17', '-nowarn', '-d', str(out), *files],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return r
        nested = sorted(p.name for p in (out / 'com/yourname/radaraddon/ai/acm/train').glob('*.class') if '$' in p.name)
        nested += sorted(p.name for p in (out / 'com/yourname/radaraddon/ai/acm').glob('Acm*Genome*.class') if '$' in p.name)
        if nested:
            return subprocess.CompletedProcess(['javac'], 1, 'FAIL nested classes ' + ' '.join(nested), '')
        files_dir = tmp / 'files'
        files_dir.mkdir()
        return subprocess.run([tool('java'), '-cp', str(out), 'AcmTrainHarness', str(files_dir)],
                              capture_output=True, text=True)


def patched(name: str, *pairs: tuple[str, str]) -> dict:
    path = next(p for p in [ACM / name, MAN / name, TRAIN / name] if p.exists())
    text = read(path)
    for old, new in pairs:
        if text.count(old) < 1:
            raise SystemExit(f'demo patch did not match in {name}: {old}')
        text = text.replace(old, new)
    return {name: text}


DEMOS = [
    ('default crank drifts from AcmBrain.CRANK_DEG',
     patched('AcmGenome.java', ('0.0, 45.0, 1500.0, 2500.0', '0.0, 50.0, 1500.0, 2500.0')),
     'genome defaults equal current constants'),
    ('no engagement terms in fitness',
     patched('AcmFitness.java', ('W_NEVER = 8.0;', 'W_NEVER = 0.0;'), ('W_DISENGAGE = 5.0;', 'W_DISENGAGE = 0.0;'),
             ('W_ENGAGE = 6.0;', 'W_ENGAGE = 0.0;')),
     'never-engage is penalized below an even trade'),
    ('no ammo term in fitness',
     patched('AcmFitness.java', ('W_AMMO = 0.75;', 'W_AMMO = 0.0;')),
     'ammo waste penalized'),
    ('no early-kill fixed bonus',
     patched('AcmFitness.java', ('W_EARLY = 3.0;', 'W_EARLY = 0.0;')),
     'early kill earns a fixed bonus'),
    ('no late-drag penalty',
     patched('AcmFitness.java', ('W_LATE = 4.0;', 'W_LATE = 0.0;')),
     'later in the second half scores lower'),
    ('500m kept inside TAOV expire',
     patched('AcmTrainRanges.java', ('TAOV_EXPIRE_M = 550.0;', 'TAOV_EXPIRE_M = 0.0;')),
     '500 dropped, 800 kept'),
    ('no exhaust term',
     patched('AcmFitness.java', ('W_EXHAUST = 2.5;', 'W_EXHAUST = 0.0;')),
     'emptying enemy racks while surviving scores higher'),
    ('no tactic-try term',
     patched('AcmFitness.java', ('W_TRY = 2.5;', 'W_TRY = 0.0;')),
     'holding a new tactic scores higher'),
    ('no gun-hit term',
     patched('AcmFitness.java', ('W_GUN = 4.0;', 'W_GUN = 0.0;')),
     'gun hits score higher'),
    ('no coop-kill term',
     patched('AcmFitness.java', ('W_COOP = 3.0;', 'W_COOP = 0.0;')),
     'cooperative kill scores higher than a solo kill'),
    ('ABORT rounds counted',
     patched('AcmTrainState.java', ('\t\t\tattempt++;\n\t\t\tif (attempt <= MAX_RETRIES) return false;',
                                    '\t\t\tattempt++;\n\t\t\tvalidThisGen++;\n\t\t\tvalidTotal++;\n\t\t\treturn advance();')),
     'ABORT not counted: the same round is retried'),
    ('crank ignores the genome',
     patched('AcmBrain.java', ('AcmGenome.value(genome, AcmGenome.CRANK_DEG, CRANK_DEG)', 'CRANK_DEG')),
     'brain: non-default genome changes brain behaviour (crank wired)'),
    ('mapping never released',
     patched('AcmGenomes.java', ('\t\tASSIGNED.remove(key);\n\t\tACM_SIDE.remove(key);\n\t\tTACTICS.remove(key);\n\t\tfor', '\t\tfor')),
     'mapping cleared after the round'),
    ('jar tiers before world tiers',
     patched('AcmTierBook.java', ('return parse(worldJson, SOURCE_WORLD);', 'return parse(jarJson != null ? jarJson : worldJson, jarJson != null ? SOURCE_JAR : SOURCE_WORLD);')),
     'tiers: world file wins over jar'),
    ('run.json drops round results',
     patched('AcmTrainState.java', ('if (o instanceof Map) s.results.get(i).add(AcmRoundResult.fromMap((Map<?, ?>) o));', '')),
     'run.json round trip is lossless'),
]


def harness_checks(demo: bool):
    r = run_harness()
    print(r.stdout.strip())
    if r.returncode != 0 or 'PASS all' not in r.stdout:
        fail('training harness\n' + r.stderr[-2000:])
        return
    ok('training harness on the real classes')
    if not demo:
        return
    for label, over, must in DEMOS:
        m = run_harness(over)
        text = m.stdout + m.stderr
        if m.returncode == 0 or ('FAIL ' + must) not in text:
            fail(f'demo "{label}" did not fail "{must}"\n' + text[-1500:])
        else:
            print(f'demo fail {label}: {must}')


OFFLINE = (30, 12, 24, 1, 400)  # acm_train_offline.py defaults: generations, population, duels, seed, held-out


def offline_checks(demo: bool):
    gens_n, pop, duels, seed, held = OFFLINE
    with tempfile.TemporaryDirectory() as d:
        out = Path(d) / 'tiers.json'
        res = offline.run_offline(gens_n, pop, duels, seed, out, held)
        gens = res['gens']
        first = gens[0][1]
        late = sum(m for _, m in gens[-3:]) / 3.0
        print(f"offline: {res['duels']} duels {res['seconds']:.1f}s mean gen0 {first:.3f} -> last3 {late:.3f}; "
              f"held-out default {res['heldout_default']:.3f} -> champion {res['heldout_champion']:.3f}")
        expected = gens_n * pop * duels
        if len(gens) != gens_n or res['duels'] < expected:
            fail('offline run did not evaluate every generation x candidate x duel')
        if not late > first:
            fail(f'offline mean fitness did not rise over generations ({first} -> {late})')
        if not res['heldout_champion'] > res['heldout_default'] + 0.5:
            fail('offline champion does not beat the default genome on held-out duels')
        else:
            ok(f'offline pre-train (seed {seed}) improves fitness over generations and on {held} held-out duels')
        text = out.read_text(encoding='utf-8')
        if not all(f'"{k}"' in text for k in ('rookie', 'veteran', 'ace')) or '"version": 1' not in text:
            fail('offline tiers.json missing rookie/veteran/ace')
        else:
            ok('offline tool writes tiers.json (rookie/veteran/ace, same format as train export)')
        champ = res.get('champion', '')
        moved = re.findall(r'"(crankDeg|wvrRange|terminalRange|fireAggrOffset)":([-\d.E]+)', champ)
        if dict(moved) != {'crankDeg': '45', 'wvrRange': '1500', 'terminalRange': '300', 'fireAggrOffset': '0'}:
            fail('offline run moved fields outside the maneuver subset: ' + str(moved))
        else:
            ok('offline run only breeds the maneuver subset (missile/defense thresholds stay default)')
        a = offline.run_offline(4, 6, 6, 9, Path(d) / 'a.json', 20)
        b = offline.run_offline(4, 6, 6, 9, Path(d) / 'b.json', 20)
        if a['champion'] != b['champion'] or a['gens'] != b['gens']:
            fail('offline run not reproducible on a fixed seed')
        else:
            ok('offline run reproducible on a fixed seed')
        if demo:
            ev = read(TRAIN / 'AcmEvolution.java')
            old = 'v[i] + rng.nextGaussian() * sigma * (AcmGenome.MAX[i] - AcmGenome.MIN[i])'
            if ev.count(old) != 2:
                raise SystemExit('offline demo patch anchor missing')
            res3 = offline.run_offline(6, 6, 6, seed, Path(d) / 'frozen.json', 60,
                                       {'AcmEvolution.java': ev.replace(old, 'v[i]')})
            if res3['heldout_champion'] > res3['heldout_default'] + 0.5:
                fail('demo frozen evolution still "improved" (offline check is not sensitive)')
            else:
                print('demo fail frozen evolution (no mutation): champion == default on held-out duels')


def source_guards():
    fighter = strip(read(SRC / 'ai/FighterAirPilot.java'))
    if fighter.count('AcmToggle.enabled(sl, myId)') != 1 or 'AcmToggle.enabled(sl)' in fighter:
        fail('FighterAirPilot must check the per-ship ACM switch AcmToggle.enabled(sl, myId) once')
    pilot = strip(read(ACM / 'AcmPilot.java'))
    for need in ('AcmGenome genome = maneuver.genome(myId);', 'brain.genome(genome);', 'threat.genome(genome);',
                 'brain.aggression(AcmFireControl.personaAggression(AcmToggle.aggression(), persona.aggression));'):
        if need not in pilot:
            fail('AcmPilot lacks ' + need)
    ok('AcmPilot / FighterAirPilot use the side genome and the per-ship switch')
    runner = strip(read(BENCH / 'BenchRunner.java'))
    assign = runner[runner.index('private void assignPlan('):]
    if 'AcmGenomes.assign(id,' not in assign or 'assignedIds.add(id);' not in assign:
        fail('BenchRunner.assignPlan must register the side genome per spawned ship')
    if runner.count('releaseAssigned();') != 2 or 'AcmGenomes.release(id)' not in runner:
        fail('BenchRunner must release the mapping at cleanup and session end')
    begin = runner[runner.index('private void beginRound()'):runner.index('private void tickInner()')]
    if 'ArenaTeamRegistry.isActive()' not in begin or 'driver.nextRound(round)' not in begin:
        fail('driven bench session must check the arena before each round and ask the driver')
    if 'if (ArenaTeamRegistry.isActive()) return "arena match active";' not in runner:
        fail('BenchRunner.start must keep refusing during an arena match')
    if 'withOpeningGap(' not in begin or 'openingGapM()' not in begin:
        fail('driven rounds must apply openingGapM only when the plan sets it')
    if 'withPerSide(' not in begin or 'perSide()' not in begin:
        fail('driven rounds must apply perSide when the plan sets it')
    scene = read(BENCH / 'BenchScenario.java')
    if 'HOSTED_HALF_M = 400.0' not in scene:
        fail('ordinary hosted geometry must stay 800 m (HOSTED_HALF_M=400)')
    if 'gapM * 0.5' not in scene:
        fail('withOpeningGap must use half-gap (two-plane spacing, not a doubled radius)')
    planTxt = read(BENCH / 'BenchRoundPlan.java')
    if 'double openingGapM' not in planTxt:
        fail('BenchRoundPlan must carry openingGapM (0 = ordinary bench geometry)')
    if 'int perSide' not in planTxt:
        fail('BenchRoundPlan must carry perSide for 1v1/2v2/3v3 mix')
    ok('BenchRunner: per-round genome mapping set at spawn, cleared at cleanup/session end; arena guard')
    trainer = strip(read(TRAIN / 'AcmTrainer.java'))
    if 'AcmSavedData' in trainer or 'setEnabled' in trainer or 'setTier' in trainer:
        fail('AcmTrainer must never write the saved /radar_acm settings')
    for body in ('public void sessionEnded(', 'public static synchronized void onServerStopping(',
                 'public static synchronized void clearSession('):
        part = trainer[trainer.index(body):]
        part = part[:part.index('\n\t}')]
        if 'AcmToggle.trainingAggression(Double.NaN)' not in part:
            fail(body + ' must drop the training aggression override')
    if 'BenchRunner.startDriven(' not in trainer or 'BenchRunner.stop("train stop")' not in trainer:
        fail('AcmTrainer must drive BenchRunner and stop it on train stop')
    if 'Boolean.TRUE, p.opponentGenome' not in trainer or 'p.vsChampion ? Boolean.TRUE : Boolean.FALSE' not in trainer:
        fail('training rounds: blue ACM on with candidate; red champion (ACM on) or legacy (ACM off)')
    if 'tally.firstLossTick(them)' not in trainer or 'acm.ammoStart(them)' not in trainer:
        fail('train fitness must record first kill tick and enemy starting ammo')
    if 'AcmGenomes.yoyoTicksMatching(genome)' not in trainer or 'AcmGenomes.scissorsTicksMatching(genome)' not in trainer:
        fail('train fitness must record blue High Yo-Yo / lag / scissors hold ticks')
    if 'acm.gunHits(us)' not in trainer and 'acm.gunHits("blue")' not in trainer:
        fail('train fitness must record blue gun hits on the enemy')
    if 'tally.coopKills(us)' not in trainer:
        fail('train fitness must record cooperative kills')
    if 'AcmTrainModes.pick(' not in read(TRAIN / 'AcmTrainState.java'):
        fail('training must pick 1v1/2v2/3v3 from the round seed when mixing')
    if 'AcmTrainHall.due(' not in read(TRAIN / 'AcmTrainState.java') or 'startHall()' not in read(TRAIN / 'AcmTrainState.java'):
        fail('training must queue a champion meet every two generations')
    if 'TRAIN_FIGHT_TICKS = 4800' not in trainer or 'TRAIN_SETTLE_TICKS = 40' not in trainer:
        fail('training fight must be 4 min and settle 2 s')
    if 'withIdFightSettle(' not in trainer:
        fail('training must set fight/settle on the scene without editing properties')
    if 'AcmTrainRanges.pick(p.seed)' not in trainer:
        fail('training must pick the opening gap from the round seed')
    if 'consumeProgress()' not in trainer or 'writeProgress(' not in trainer or 'AcmTierBook.install(approved)' not in trainer or 'acknowledgePublication()' not in trainer:
        fail('training must publish validated book then acknowledge only after write/install')
    if 'if (aborted && stopRequested) return;' not in trainer:
        fail('the ABORT caused by train stop must not consume a retry')
    ok('AcmTrainer: bench-driven, ACM per side, global settings untouched, override dropped on end/stop')
    events = strip(read(TRAIN / 'AcmTrainEvents.java'))
    for need in ('ServerStartedEvent', 'AcmTierFiles.reload(event.getServer())', 'AcmTrainer.onServerStopping()',
                 'AcmGenomes.clearAll()', 'AcmTierBook.install(null)'):
        if need not in events:
            fail('AcmTrainEvents lacks ' + need)
    cmds = read(ACM / 'AcmCommands.java')
    for need in ('Commands.literal("train")', 'Commands.literal("start")', 'Commands.literal("resume")',
                 'Commands.literal("export")', 'Commands.literal("reload")', 'AcmTrainer.status(', 'AcmTrainer.stop()',
                 'StringArgumentType.greedyString()', 'requires(s -> s.hasPermission(2))'):
        if need not in cmds:
            fail('AcmCommands lacks ' + need)
    ok('/radar_acm train|train status|stop|resume|export and tier reload registered (op 2)')
    for p in sorted(TRAIN.glob('*.java')):
        t = strip(read(p))
        if re.search(r'^\s*(?:public\s+)?(?:enum|record)\s', t, re.M) or re.search(r'\bswitch\s*\(', t):
            fail(p.name + ' uses enum/record/switch')
        if re.search(r'\n[ \t]+(?:public |private |protected |static |final |abstract )*(?:class|interface|enum|record)\s+\w', t):
            fail(p.name + ' declares a nested type')
        if re.search(r'\)\s*->|\w\s*->', t):
            fail(p.name + ' uses a lambda')
    ok('ai/acm/train: top-level classes only, no lambdas/switch/enum/record')
    r = subprocess.run([sys.executable, str(ROOT / 'tools/ai/check_ai_sense_guard.py')], capture_output=True, text=True)
    acm_hits = [l for l in r.stdout.splitlines() if l.startswith('FAIL') and '/ai/acm/' in l]
    if acm_hits:
        fail('sense guard (ai/acm incl. train): ' + acm_hits[0])
    else:
        ok('sense guard: no fairness violation in ai/acm, ai/acm/maneuver, ai/acm/train')
    if (ROOT / 'src/main/resources/data/radaraddon/acm/tiers.json').exists():
        try:
            import json
            data = json.loads(read(ROOT / 'src/main/resources/data/radaraddon/acm/tiers.json'))
            if not any(k in data for k in ('rookie', 'veteran', 'ace')):
                fail('shipped tiers.json has no tier')
        except ValueError as e:
            fail('shipped tiers.json is not JSON: ' + str(e))
    else:
        ok('no shipped tiers.json yet: generated personas stay (unchanged behaviour)')


def main() -> int:
    demo = '--no-demo' not in sys.argv
    harness_checks(demo)
    offline_checks(demo)
    source_guards()
    if failures:
        print(f'{len(failures)} failure(s)')
        return 1
    print('PASS test_acm_train')
    return 0


if __name__ == '__main__':
    sys.exit(main())
