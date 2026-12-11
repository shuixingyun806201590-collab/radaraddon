#!/usr/bin/env python3
"""Real MC/JDK17 API compile and actual prepare-entry regressions for sky flashes.

World, renderer ownership, the shared cloud-column service and device are controlled
boundaries. The original eight visual assertions are compiled and executed verbatim.
The baseline uses the exact d9 production sources; only the new helper is supplied
as an unused dependency so the same direct-helper boundary tests can also compile.
"""
import argparse
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
PREVIOUS = ROOT / 'tools/ai/weather_rain2/thunder'
spec = importlib.util.spec_from_file_location('wx2_thunder_boundaries', PREVIOUS / 'run.py')
previous = importlib.util.module_from_spec(spec)
spec.loader.exec_module(previous)
NEW_HELPER = 'dhground/client/cloud/StormSkyFlashCoverage.java'
CASES = {
    'near': None,
    'edge': None,
    'outside_edge': 'beyond two kilometres cannot brighten the whole scene',
    'far': 'four kilometre flash cannot brighten the whole scene',
    'no_cloud': 'near storm with no actual cloud overhead cannot brighten the scene',
    'unready_cloud': 'missing cloud shape fails closed for global lighting',
    'inside': 'camera inside cloud is excluded from global sky flashes',
    'above': 'camera above cloud is excluded from global sky flashes',
    'dry_listener': "dry camera cannot inherit another storm's global sky flash",
    'dry_source': 'dissipated source cannot brighten a different storm',
    'gap': 'separate storm regions cannot share global sky lighting',
    'camera_outside': 'visual global lighting follows the camera rather than a covered player',
    'camera_inside': None,
    'repeat': None,
    'stronger': None,
    'owner_disabled': None,
    'weather_disabled': None,
    'weather_unready': None,
    'world': "new world does not inherit a former world's covered global flash",
    'reload': 'resource reload without shape cannot relight the whole scene',
    'invalid': None,
}


def identity(path):
    content = path.read_bytes()
    return {'source': str(path), 'sha256': hashlib.sha256(content).hexdigest(),
            'git_blob': hashlib.sha1(b'blob ' + str(len(content)).encode() + b'\0' + content).hexdigest()}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--root', type=Path, default=ROOT)
    parser.add_argument('--java', type=Path, required=True)
    parser.add_argument('--client-classpath', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--baseline', type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    cp = args.client_classpath.read_text().strip()
    sources = []
    identities = []
    for name in previous.PRODUCTION + [NEW_HELPER]:
        relative = Path('src/main/java/com/yourname/radaraddon') / name
        source = (args.baseline or args.root) / relative
        fallback = not source.exists() and name == NEW_HELPER
        if fallback:
            source = args.root / relative
        snapshot = args.output / 'production' / relative
        snapshot.parent.mkdir(parents=True, exist_ok=True)
        snapshot.write_bytes(source.read_bytes())
        identities.append(dict(path=str(relative), unused_new_dependency_in_baseline=fallback, **identity(source)))
        sources.append(snapshot)
    for name in ('PlaySoundEvent.java', 'SoundEvent.java'):
        source = PREVIOUS / 'reference' / name
        snapshot = args.output / 'forge-reference' / name
        snapshot.parent.mkdir(parents=True, exist_ok=True)
        snapshot.write_bytes(source.read_bytes())
        sources.append(snapshot)
    version = subprocess.run([str(args.java), '-version'], capture_output=True, text=True, check=True)
    retained = ROOT / 'tools/ai/weather_immersion/sound_lightning/WeatherAudioChecks.java'
    report = {
        'baseline_source_root': str(args.baseline) if args.baseline else None,
        'real_forge_runtime': False, 'real_cloud_column_in_this_suite': False,
        'real_audio_device': False, 'java_runtime': version.stdout + version.stderr,
        'production': identities, 'retained_visual_assertions': identity(retained),
        'controlled_boundaries': ['client world/time', 'render ownership and camera', 'cloud-column service',
                                  'regional-weather access service', 'Forge event infrastructure', 'GL program and audio device'],
        'stages': {},
    }
    failures = []
    for api in (True, False):
        stage = 'api' if api else 'behavior'
        work = args.output / stage
        work.mkdir(exist_ok=True)
        fixtures = previous.fixtures(work / 'fixtures', api)
        classes = work / 'classes'
        classes.mkdir(exist_ok=True)
        command = [str(args.java), '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-proc:none', '--release', '17',
                   '-encoding', 'UTF-8', '-cp', cp, '-d', str(classes), *map(str, fixtures), *map(str, sources)]
        if not api:
            command += [str(retained), str(HERE / 'SkyFlashChecks.java')]
        run = subprocess.run(command, capture_output=True, text=True)
        (work / 'compile.txt').write_text(run.stdout + run.stderr)
        report['stages'][stage + '_compile'] = {'exit': run.returncode, 'command': command}
        if run.returncode:
            failures.append(stage + '_compile')
            print(run.stdout + run.stderr)
            break
        if api:
            continue
        for case, counterexample in [('retained_visual', None)] + list(CASES.items()):
            main_class = 'WeatherAudioChecks' if case == 'retained_visual' else 'SkyFlashChecks'
            mode = 'visual' if case == 'retained_visual' else case
            command = [str(args.java), '-cp', str(classes) + os.pathsep + cp,
                       'com.yourname.radaraddon.dhground.client.cloud.' + main_class, mode]
            run = subprocess.run(command, capture_output=True, text=True)
            log = run.stdout + run.stderr
            (work / (case + '.txt')).write_text(log)
            expect_failure = args.baseline is not None and counterexample is not None
            passed = (run.returncode != 0 and 'AssertionError' in log and counterexample in log) if expect_failure else run.returncode == 0
            report['stages'][case] = {'exit': run.returncode, 'expected_old_failure': expect_failure,
                                     'passed_expectation': passed, 'output': log, 'command': command}
            if not passed:
                failures.append(case)
                print(log)
            print(('EXPECTED_OLD_FAILURE ' if expect_failure and passed else 'PASS ' if passed else 'FAIL ') + case)
    report['failures'] = failures
    # Record the exact classpath once, rather than repeating dozens of long jar
    # paths in every command. Replacing this token reconstructs each actual argv.
    report['command_classpath_token'] = {'token': '@MC_CLASSPATH@', 'value': cp}
    for stage in report['stages'].values():
        if 'command' in stage:
            stage['command'] = [value.replace(cp, '@MC_CLASSPATH@') for value in stage['command']]
    (args.output / 'results.json').write_text(json.dumps(report, indent=2) + '\n')
    if failures:
        raise SystemExit('FAILED: ' + ', '.join(failures))
    print('PASS actual API compile, retained visual assertions and sky-flash entry/coverage cases')


if __name__ == '__main__':
    main()
