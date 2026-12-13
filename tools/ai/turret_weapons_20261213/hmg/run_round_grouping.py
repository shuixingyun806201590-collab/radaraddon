#!/usr/bin/env python3
"""Execute exact pure RCWS classes plus the unchanged BE source-identity method.

The only fixtures are packed block positions and the external contraption lookup.
Neither scan grouping nor round motion is copied into the harness. The full old
RcwsRoundSim source must compile and then reproduce the overbroad query corridor.
"""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
BASE = ROOT / 'src/main/java/com/yourname/radaraddon'
PRODUCTION = ['rcws/RcwsStationKey.java', 'rcws/RcwsRound.java',
              'rcws/RcwsRoundSim.java', 'rcws/RcwsBallistics.java']
BE = 'rcws/RcwsStationBlockEntity.java'
DECLARATION = 'public RcwsStationKey roundSource()'
EXPECTED = 'same local cell on distant contraptions stays in two narrow query corridors'

LOOKUP = '''package com.yourname.radaraddon.contraption.weapon;
import java.util.IdentityHashMap;
import java.util.UUID;
/** Boundary only: no grouping, source selection, ballistics, or round logic. */
public final class ContraptionWeapons {
    public record Position(long packed) { public long asLong() { return packed; } }
    public record Address(UUID entityUuid) {}
    public record Mount(Address address, Position local) {}
    private static final IdentityHashMap<Object, Mount> MOUNTS = new IdentityHashMap<>();
    public static Mount byBE(Object be) { return MOUNTS.get(be); }
    public static void mount(Object be, UUID host, long local) {
        MOUNTS.put(be, new Mount(new Address(host), new Position(local)));
    }
}
'''


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def extract_method(text):
    start = text.index(DECLARATION)
    end = text.index('{', start) + 1
    depth = 1
    while depth:
        if text[end] == '{':
            depth += 1
        elif text[end] == '}':
            depth -= 1
        end += 1
    return text[start:end]


def run(command):
    result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    return result.returncode, result.stdout


def build(javac, label, method, old_sim=None):
    home = HERE / 'build' / ('grouping-' + label)
    if home.exists():
        shutil.rmtree(home)
    source = home / 'src'
    classes = home / 'classes'
    classes.mkdir(parents=True)
    files = []
    for name in PRODUCTION:
        target = source / 'com/yourname/radaraddon' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        if name == 'rcws/RcwsRoundSim.java' and old_sim is not None:
            target.write_bytes(old_sim)
        else:
            shutil.copyfile(BASE / name, target)
        files.append(target)
    fixtures = {
        'contraption/weapon/ContraptionWeapons.java': LOOKUP,
        'rcws/RcwsRoundSourceExtract.java': '''package com.yourname.radaraddon.rcws;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.Position;
public final class RcwsRoundSourceExtract {
    private final Position position;
    public RcwsRoundSourceExtract(long packed) { position = new Position(packed); }
    public Position getBlockPos() { return position; }
''' + method + '\n}\n',
    }
    for name, content in fixtures.items():
        target = source / 'com/yourname/radaraddon' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content)
        files.append(target)
    test = source / 'com/yourname/radaraddon/rcws/RoundGroupingTest.java'
    shutil.copyfile(HERE / 'RoundGroupingTest.java', test)
    files.append(test)
    command = [str(javac), '--release', '17', '-proc:none', '-encoding', 'UTF-8',
               '-d', str(classes)] + [str(path) for path in files]
    code, output = run(command)
    return classes, code, output


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--jdk', type=Path, required=True)
    args = parser.parse_args()
    evidence = HERE / 'evidence'
    evidence.mkdir(exist_ok=True)
    before = {name: digest(BASE / name) for name in PRODUCTION + [BE]}
    method = extract_method((BASE / BE).read_text())
    classes, compile_code, output = build(args.jdk / 'bin/javac', 'current', method)
    (evidence / 'compile-grouping-current.log').write_text(output)
    if compile_code:
        print(output)
        raise SystemExit(compile_code)
    current_code, output = run([str(args.jdk / 'bin/java'), '-cp', str(classes),
                                'com.yourname.radaraddon.rcws.RoundGroupingTest'])
    (evidence / 'behavior-grouping-current.log').write_text(output)
    print(output, end='')
    if current_code:
        raise SystemExit(current_code)

    baseline = json.loads((HERE / 'grouping-baseline-reference.json').read_text())
    old_bytes = baseline['content'].encode('utf-8')
    old_blob = hashlib.sha1(('blob ' + str(len(old_bytes)) + '\0').encode() + old_bytes).hexdigest()
    if baseline['baseline'] != '863789e6b86a354ce432184222c224ae12f94d29' or old_blob != '08989f19ef6abb0f0c44e6df6556bff2d3742771' or old_blob != baseline['sha']:
        raise SystemExit('Old source must match the immutable original Git blob')
    classes, old_compile, output = build(args.jdk / 'bin/javac', 'baseline', method, old_bytes)
    (evidence / 'compile-grouping-baseline.log').write_text(output)
    if old_compile:
        print(output)
        raise SystemExit('Old source must compile before its failure counts as a counterexample')
    old_code, output = run([str(args.jdk / 'bin/java'), '-cp', str(classes),
                            'com.yourname.radaraddon.rcws.RoundGroupingTest', 'distinct-hosts'])
    (evidence / 'behavior-grouping-baseline.log').write_text(output)
    valid = old_code != 0 and EXPECTED in output
    print(('PASS' if valid else 'FAIL') + ' exact old-source grouping counterexample')
    if not valid:
        print(output)
    unchanged = all(digest(BASE / name) == value for name, value in before.items())
    result = {
        'status': 'PASS' if valid and unchanged else 'FAIL',
        'productionSources': {'src/main/java/com/yourname/radaraddon/' + name: value for name, value in before.items()},
        'completeProductionFiles': PRODUCTION,
        'extractedMethod': {'file': BE, 'declaration': DECLARATION,
                            'sha256': hashlib.sha256(method.encode()).hexdigest()},
        'unchangedDuringExecution': unchanged,
        'currentCompileExitCode': compile_code,
        'currentTestExitCode': current_code,
        'baselineControl': {
            'replacedProductionPath': baseline['path'],
            'immutableBaseline': baseline['baseline'],
            'oldGitBlobSha': old_blob,
            'oldSourceSha256': hashlib.sha256(old_bytes).hexdigest(),
            'compileExitCode': old_compile,
            'testExitCode': old_code,
            'expectedAssertion': EXPECTED,
            'behavioralCounterexample': valid,
        },
        'jdk': str(args.jdk),
        'harnessSha256': digest(HERE / 'RoundGroupingTest.java'),
        'runnerSha256': digest(Path(__file__)),
        'boundary': 'Only packed position values and external ContraptionWeapons.byBE lookup are fixtures; grouping and motion use full production sources.',
        'notValidated': ['Actual ServerLevel living-entity traversal or tick CPU time',
                         'Complete RcwsRoundService execution',
                         'Native Minecraft/Create/TAOV/VS runtime or network transport'],
    }
    (evidence / 'grouping-result.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
    raise SystemExit(0 if valid and unchanged else 1)


if __name__ == '__main__':
    main()
