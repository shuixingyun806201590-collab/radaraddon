#!/usr/bin/env python3
"""Run actual contact memory with real Minecraft Vec3, without a game or world substitute."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    prior = json.loads((HERE.parent / 'ifv8_combat_20261213/evidence/api-command.json').read_text())
    javac = Path(prior[0]); java = javac.with_name('java')
    cp = prior[prior.index('-cp')+1]
    jars = [Path(p) for p in cp.split(os.pathsep)]
    if not javac.is_file() or not all(p.is_file() for p in jars):
        raise SystemExit('Missing real JDK/MC dependency; refusing substitute')
    source = ROOT / 'src/main/java/com/yourname/radaraddon/ai/ground/ifv/GroundIfvContact.java'
    source_hash = digest(source)
    build = HERE / 'build/contact'
    if build.exists(): shutil.rmtree(build)
    build.mkdir(parents=True); (build / 'empty').mkdir()
    command = [str(javac), '-proc:none', '-implicit:none', '--release', '17', '-encoding', 'UTF-8',
               '-sourcepath', str(build/'empty'), '-cp', cp, '-d', str(build), str(source), str(HERE/'ContactChecks.java')]
    evidence = HERE / 'evidence'; evidence.mkdir(exist_ok=True)
    compile_result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (evidence/'contact-javac.log').write_text(compile_result.stdout)
    record = {'scope': 'Actual production contact state and genuine MC Vec3; no world/game runtime',
              'compileExitCode': compile_result.returncode, 'source': str(source.relative_to(ROOT)), 'sourceSha256': source_hash,
              'testSha256': digest(HERE/'ContactChecks.java')}
    if compile_result.returncode == 0:
        run = subprocess.run([str(java), '-ea', '-Xverify:all', '-cp', str(build)+os.pathsep+cp,
                              'com.yourname.radaraddon.ai.ground.ifv.ContactChecks'],
                             text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=30)
        (evidence/'contact-behavior.log').write_text(run.stdout)
        record['behaviorExitCode'] = run.returncode
        print(run.stdout)
    else:
        print(compile_result.stdout)
    record['unchangedDuringVerification'] = source_hash == digest(source)
    (evidence/'contact-result.json').write_text(json.dumps(record, ensure_ascii=False, indent=2)+'\n')
    raise SystemExit(0 if compile_result.returncode == 0 and record.get('behaviorExitCode') == 0 and record['unchangedDuringVerification'] else 1)


if __name__ == '__main__': main()
