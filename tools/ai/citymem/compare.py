"""JDK 17, offline. Compare the installed planner with this tree, including write order."""
from io import BytesIO
import os
from pathlib import Path
import re
import runpy
import subprocess
import tempfile
from zipfile import ZipFile

AI = Path(__file__).resolve().parents[1]
ROOT = AI.parents[1]
BASE = 'e6e055beada7a2bffc81040cdfe91d8d43c9f984'
PKG = 'com.yourname.radaraddon.campaign'
CAMPAIGN = 'src/main/java/' + PKG.replace('.', '/')
SCENES = runpy.run_path(str(AI / 'city102/check.py'))['SCENES']
# Same worker throughout. Repeat the first town after a capital and two large towns.
CASES = [*SCENES, '230:17:flat', '380:-91:coast', '496:20261226:hill', SCENES[0]]
JVM = ['-XX:ActiveProcessorCount=2', '-XX:+UseSerialGC']

# Extend PlanBench after its allocation counter stops. Preserve iteration order, including
# for sets that may affect later placement. PlanBench already normalizes elapsed ms in logs.
EXTRA = """
        add(Arrays.hashCode(h.ground)); add(Arrays.hashCode(h.water));
        for (var table : List.of(plan.streetKind, plan.fortLevel)) {
            add(table.size()); table.forEach((cell, v) -> { add(cell); add(v); });
        }
        plan.signs.forEach((k, v) -> { add(k); add(Arrays.hashCode(v)); });
        plan.airportBanks.forEach((k, v) -> { add(k); add(Arrays.hashCode(v)); });
        for (var set : List.of(plan.quay, plan.bridge, plan.haven, plan.dock, plan.slipway,
                plan.breakwater, plan.pier, plan.navalPier, plan.moorings, plan.fort, plan.fortZone,
                plan.runway, plan.monument, plan.yardPaths, plan.embankment, plan.naval, plan.portWater,
                plan.portQuay, plan.portPiers, plan.moles, plan.lowerQuay, plan.upperQuay, plan.quayWall,
                plan.quayStairs, plan.stairWalls, plan.marina, plan.railWorks)) {
            add(set.size()); for (long k : set) add(k);
        }
        for (var list : List.of(plan.ships, plan.boats))
            for (var set : list) { add(set.size()); for (long k : set) add(k); }
        for (var list : List.of(plan.flak, plan.guns, plan.railTrack, plan.railBinds))
            for (var row : list) add(Arrays.hashCode(row));
        for (var row : plan.railCurves) add(Arrays.hashCode(row));
        for (var list : List.of(plan.streets, plan.portStreets, plan.portFronts))
            for (var s : list) {
                add(s.kind); add(Arrays.hashCode(s.level)); add(Arrays.hashCode(s.x));
                add(Arrays.hashCode(s.z)); add(Arrays.hashCode(s.dx)); add(Arrays.hashCode(s.dz));
            }
        for (var b : plan.houses) {
            add(b.type.hashCode()); add(Arrays.hashCode(b.rect)); add(b.floor); add(b.facing);
            add(b.doorX); add(b.doorY); add(b.doorZ); add(b.outX); add(b.outZ); add(b.height);
            if (b.cells != null) for (long k : b.cells) add(k);
        }
        for (var s : plan.sites) { add(s.stage); for (long k : s.blocks) add(k); }
        for (var y : plan.yards) { add(y.kind); for (long k : y.blocks) add(k); }
        for (var m : plan.airportMarks) { add(m.what.hashCode()); add(m.id.hashCode()); add(m.x); add(m.y); add(m.z); }
        add(plan.legacyTramLinks.hashCode()); add(Arrays.hashCode(plan.natureCount));
"""


def harness():
    code = (AI / 'city62/plan/PlanBench.java').read_text(encoding='utf-8')
    for token, replacement in [
        ('for (String arg : args) run(arg);', 'CityPlan.runWorker(() -> { for (String arg : args) run(arg); }, () -> {});'),
        ('long tid=', 'if (!bean.isThreadAllocatedMemoryEnabled()) throw new AssertionError("thread allocation counter disabled"); long tid='),
        ('if (plan.size()==0)', EXTRA + '        if (plan.size()==0)'),
    ]:
        if code.count(token) != 1:
            raise AssertionError(f'PlanBench changed at {token}')
        code = code.replace(token, replacement)
    return code


def measure(out, old):
    out.mkdir()
    root = ROOT
    if old:
        # A partial source overlay can let javac pick current helpers when compiling the baseline.
        root = out / 'baseline'
        archive = subprocess.check_output(['git', 'archive', '--format=zip', BASE, CAMPAIGN + '/city',
                                           CAMPAIGN + '/rail', 'src/main/resources/radaraddon/city'], cwd=ROOT)
        with ZipFile(BytesIO(archive)) as files:
            files.extractall(root)
    fixture = out / 'PlanBench.java'
    fixture.write_text(harness(), encoding='utf-8')
    subprocess.run(['javac', *['-J' + opt for opt in JVM], '-J-Xmx320m', '--release', '17', '-proc:none',
                    '-encoding', 'UTF-8', '-classpath', out, '-sourcepath', root / 'src/main/java',
                    '-d', out, fixture], cwd=out, check=True)
    cp = os.pathsep.join(map(str, [out, root / 'src/main/resources']))
    if not old:
        subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-proc:none', '-classpath', out,
                        '-d', out, AI / 'citymem/ColumnsCheck.java'], cwd=out, check=True)
        subprocess.run(['java', '-ea', '-cp', cp, PKG + '.city.ColumnsCheck'], cwd=out, check=True)
    output = subprocess.check_output(['java', *JVM, '-Xms128m', '-Xmx1536m', '-DincludeLog=true',
                                      '-cp', cp, PKG + '.city.PlanBench', *CASES], cwd=out, text=True)
    print(BASE[:12] if old else 'working tree', output, sep='\n', flush=True)
    rows = re.findall(r'^(.* hash=[0-9a-f]+) allocatedMiB=(\d+)', output, re.M)
    keys = [k for k, _ in rows]
    if [k.split()[0] for k in keys] != CASES or keys[0] != keys[-1]:
        raise AssertionError('missing result or stale state across plans')
    return keys, sum(int(mib) for _, mib in rows)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='citymem-') as tmp:
        before, old = measure(Path(tmp) / 'old', True)
        after, new = measure(Path(tmp) / 'new', False)
        if before != after:
            raise AssertionError([pair for pair in zip(before, after) if pair[0] != pair[1]])
        if new >= old:
            raise AssertionError(f'no reduction in planning thread allocations: {old} -> {new} MiB')
        print(f'PASS {len(CASES)} plans, summed allocated MiB {old} -> {new} ({100 * (1 - new / old):.1f}% less)')
