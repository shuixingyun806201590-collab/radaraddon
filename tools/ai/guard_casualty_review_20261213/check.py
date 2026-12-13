#!/usr/bin/env python3
"""Real production mixin callbacks + native settlement helper; explicit native host queue, no ASM or live Forge run."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
from facades import sources

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
P = 'com/yourname/radaraddon/'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--without-after-gate', action='store_true', help='Explicit mutation control: omit only the new outer native-queue gate')
    args = parser.parse_args()
    command = json.loads((HERE.parent / 'ifv8_combat_20261213/evidence/api-command.json').read_text())
    javac = command[0]
    java = str(Path(javac).with_name('java'))
    cp = command[command.index('-cp') + 1]
    names = ['mixin/taov/MixinAIManagerGuardCasualty.java', 'ai/ground/guards/GroundGuardNativeDeath.java']
    report = {'scope': __doc__, 'mutation_control': args.without_after_gate, 'production_sources': {}}
    with tempfile.TemporaryDirectory(prefix='guard-native-review-') as directory:
        work = Path(directory)
        src, classes = work / 'src', work / 'classes'
        classes.mkdir()
        for name, body in sources().items():
            target = src / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(body)
        for name in names:
            path = ROOT / 'src/main/java' / P / name
            body = path.read_text()
            report['production_sources'][str(path.relative_to(ROOT))] = hashlib.sha256(path.read_bytes()).hexdigest()
            if args.without_after_gate and name.endswith('MixinAIManagerGuardCasualty.java'):
                start = body.index('    /** A native buff can reach NO_MASS')
                end = body.index('    @Inject(method = "selfExplode"', start)
                body = body[:start] + body[end:]
            target = src / P / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(body)
        target = src / P / 'ai/ground/guards/NativeDeathChecks.java'
        target.write_bytes((HERE / 'NativeDeathChecks.java').read_bytes())
        compile_cmd = [javac, '-proc:none', '-encoding', 'UTF-8', '-cp', cp, '-d', str(classes)] + [str(p) for p in src.rglob('*.java')]
        compiled = subprocess.run(compile_cmd, text=True, capture_output=True)
        report['compile'] = {'exit': compiled.returncode, 'output': compiled.stdout + compiled.stderr}
        print(report['compile']['output'], end='')
        result = compiled
        if not compiled.returncode:
            run_cmd = [java, '-Dreview.withoutAfterGate=' + str(args.without_after_gate).lower(), '-cp', str(classes) + ':' + cp,
                       'com.yourname.radaraddon.ai.ground.guards.NativeDeathChecks']
            result = subprocess.run(run_cmd, text=True, capture_output=True)
            report['behavior'] = {'exit': result.returncode, 'output': result.stdout + result.stderr}
            print(report['behavior']['output'], end='')
    report['production_unchanged_during_run'] = all(hashlib.sha256((ROOT / name).read_bytes()).hexdigest() == digest for name, digest in report['production_sources'].items())
    output = HERE / 'evidence' / ('without-after-gate.json' if args.without_after_gate else 'current.json')
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    return result.returncode


if __name__ == '__main__':
    raise SystemExit(main())
