"""JDK 17 CPU-only planner comparison. No game, saves or Gradle. Run from the repository root."""
import os
from pathlib import Path
import re
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
JAVA = ROOT / 'src/main/java'
PKG = 'com.yourname.radaraddon.campaign'
SRC = JAVA / PKG.replace('.', '/')
BASE = '01f5e629b746f066450cf1188435d609aa39ba7c'
SCENES = ['112:91:coast', '152:93:river', '161:722:road:51', '175', '108:7:hill', '145:77:hill:38']
JVM = ['-Xms16m', '-Xmx240m', '-XX:ActiveProcessorCount=2', '-XX:+UseSerialGC']


def compile_java(out, sources, *files):
    subprocess.run(['javac', *['-J' + flag for flag in JVM], '-encoding', 'UTF-8', '--release', '17',
                    '-proc:none', '-sourcepath', os.pathsep.join(map(str, sources)), '-d', out, *files],
                   cwd=ROOT, check=True)


def compare(out, old):
    sources = [JAVA]
    if old:
        overlay = out / 'src'
        for name in ['CityPlanner.java', 'CityFarms.java']:
            path = SRC / 'city' / name
            dest = overlay / path.relative_to(JAVA)
            dest.parent.mkdir(exist_ok=True, parents=True)
            dest.write_bytes(subprocess.check_output(['git', 'show', BASE + ':' + path.relative_to(ROOT).as_posix()], cwd=ROOT))
        sources.insert(0, overlay)
    compile_java(out, sources, HERE.parent / 'city62/plan/PlanBench.java')
    cp = os.pathsep.join([str(out), str(ROOT / 'src/main/resources')])
    data = subprocess.check_output(['java', *JVM, '-DincludeLog=true', '-cp', cp,
                                    PKG + '.city.PlanBench', *SCENES], cwd=ROOT, text=True)
    print('baseline' if old else 'working tree', data, sep='\n', flush=True)
    return re.findall(r'^(.* hash=[0-9a-f]+) allocatedMiB=(\d+)', data, re.M)


def lifecycle(out):
    build = (SRC / 'CampaignCityBuild.java').read_text(encoding='utf-8')
    work = (SRC / 'CampaignCityWork.java').read_text(encoding='utf-8')
    harness = (HERE / 'Lifecycle.java').read_text(encoding='utf-8')
    harness = harness.replace('// DISCARD', work[work.index('    void discardIndex()'):work.index('    void install(Index data)')])
    harness = harness.replace('// FINISH', build[build.index('    private static int finishShapes('):build.index('    /** Block state from a plan')])
    start = build.index('                w.vorder = w.vstart = null;')
    harness = harness.replace('// VERIFY', build[start:build.index('                if (w.ox.length == 0)', start)])
    fixture = out / 'Lifecycle.java'
    fixture.write_text(harness, encoding='utf-8')
    compile_java(out, [out], fixture)
    subprocess.run(['java', *JVM, '-ea', '-cp', out, 'Lifecycle'], cwd=ROOT, check=True)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(dir=HERE, prefix='city102-') as temp:
        d = Path(temp)
        old, new = compare(d / 'old', True), compare(d / 'new', False)
        if len(old) != len(SCENES) or [k for k, _ in old] != [k for k, _ in new]:
            raise AssertionError('different plan content or write order')
        before, after = (sum(int(v) for _, v in rows) for rows in (old, new))
        if after >= before:
            raise AssertionError('no reduction in planning-thread allocations')
        print(f'PASS {len(new)} plans, summed allocated MiB {before} -> {after}', flush=True)
        lifecycle(d)
