#!/usr/bin/env python3
"""Replay the precise first-review UR77 logging regression with unchanged production fire()."""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--jdk', type=Path, required=True)
    args = parser.parse_args()
    script = ROOT / 'tools/ai/turret_weapons_20261213/ur77/run_behavior.py'
    spec = importlib.util.spec_from_file_location('ur77_recheck', script)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    old = json.loads((HERE / 'ur77-review-old-source.json').read_text())
    data = old['content'].encode()
    actual = hashlib.sha1(b'blob ' + str(len(data)).encode() + b'\0' + data).hexdigest()
    assert actual == old['sha']
    assert old['commit'] == '9cbde1855dd2cdbb6f7dd955442f375d5f6edfae'
    sources = {p: (mod.BASE / p).read_text() for p in mod.PRODUCTION + [mod.SERVER]}
    path = 'linecharge/LineChargeLauncherBlock.java'
    current = mod.method(sources[path], 'fire')
    old_method = mod.method(old['content'], 'fire')
    assert current != old_method
    sources[path] = sources[path].replace(current, old_method)
    classes, compile_code, compile_log = mod.build(args.jdk / 'bin/javac', 'review-old-diagnostic', sources)
    (HERE / 'review-old-diagnostic-compile.log').write_text(compile_log)
    assert compile_code == 0, compile_log
    code, log = mod.run([str(args.jdk / 'bin/java'), '-cp', str(classes),
                         'com.yourname.radaraddon.linecharge.Ur77AdapterTest', 'fault'])
    (HERE / 'review-old-diagnostic-behavior.log').write_text(log)
    expected = 'accepted feedback failure retains a full exception log'
    assert code != 0 and expected in log, log
    result = {'status': 'EXPECTED_FAILURE', 'oldCandidate': old['commit'],
              'oldBlob': old['sha'], 'method': 'fire',
              'oldExactMethodSha256': hashlib.sha256(old_method.encode()).hexdigest(),
              'compileExit': compile_code, 'behaviorExit': code, 'expectedAssertion': expected}
    (HERE / 'review-old-diagnostic-result.json').write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(result, indent=2))
    print(log)

if __name__ == '__main__':
    main()
