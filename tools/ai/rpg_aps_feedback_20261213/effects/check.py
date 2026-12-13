#!/usr/bin/env python3
"""Run actual feedback helper/terminals and exact APS kill methods against declared boundaries."""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import os
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
BASE = ROOT / 'src/main/java/com/yourname/radaraddon'
PRODUCTION = [
    'bread/fx/BreadCombatEffects.java', 'bread/rpg/BreadRpgTerminal.java', 'bread/rpg/BreadRpgRules.java',
    'bread/procedures/PortableRpgHeatExplode.java', 'bread/procedures/PortableRpgHeExplode.java',
]


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def method(source, signature):
    start = source.index(signature)
    cursor = source.index('{', start) + 1
    depth = 1
    while depth:
        if source[cursor] == '{': depth += 1
        if source[cursor] == '}': depth -= 1
        cursor += 1
    return source[start:cursor]


def run(command, output):
    result = subprocess.run(list(map(str, command)), cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    output.write_text(result.stdout)
    return result


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--jdk', type=Path, required=True)
    parser.add_argument('--baseline-ref', default='ab8e07bf7db3ecbc24d4021ddbc3eb640ffa4494')
    args = parser.parse_args()
    build = HERE / 'build'
    if build.exists(): shutil.rmtree(build)
    fixtures = build / 'fixtures'
    classes = build / 'classes'
    evidence = HERE / 'evidence'
    classes.mkdir(parents=True)
    evidence.mkdir(exist_ok=True)
    spec = importlib.util.spec_from_file_location('feedback_facades', HERE / 'facades.py')
    module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
    generated = []
    for path, content in module.FACADES.items():
        target = fixtures / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content)
        generated.append(target)

    engage_path = BASE / 'bread/hardkill/BreadApsEngage.java'
    header = '''package com.yourname.radaraddon.bread.hardkill;
import com.yourname.radaraddon.ActiveMissileIndex;import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.bread.fx.BreadCombatEffects;import com.yourname.radaraddon.bread.entity.ShrapnelEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;import net.minecraft.resources.ResourceLocation;import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;import net.minecraftforge.registries.ForgeRegistries;
public final class BreadApsEngage {
'''
    signatures = ['public static void kill(', 'private static void playWorld(']

    def extracted(source, destination):
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_text(header + '\n'.join(method(source, s) for s in signatures) + '\n}\n')

    current_extracted = fixtures / 'com/yourname/radaraddon/bread/hardkill/BreadApsEngage.java'
    extracted(engage_path.read_text(), current_extracted)
    prod = [BASE / p for p in PRODUCTION]
    tracked = prod + [engage_path]
    before = {str(p.relative_to(ROOT)): digest(p) for p in tracked}
    command = [args.jdk / 'bin/javac', '--release', '17', '-proc:none', '-encoding', 'UTF-8', '-d', classes,
               *prod, *generated, current_extracted, HERE / 'FeedbackChecks.java']
    compile_result = run(command, evidence / 'javac.log')
    if compile_result.returncode:
        print(compile_result.stdout); raise SystemExit(compile_result.returncode)
    current = run([args.jdk / 'bin/java', '-ea', '-cp', classes, 'com.yourname.radaraddon.bread.fx.FeedbackChecks'], evidence / 'behavior.log')
    print(current.stdout, end='')
    if current.returncode: raise SystemExit(current.returncode)

    old_terminal = subprocess.check_output(['git', 'show', args.baseline_ref + ':src/main/java/com/yourname/radaraddon/bread/rpg/BreadRpgTerminal.java'], cwd=ROOT)
    old_engage = subprocess.check_output(['git', 'show', args.baseline_ref + ':src/main/java/com/yourname/radaraddon/bread/hardkill/BreadApsEngage.java'], cwd=ROOT)
    # This local imported baseline once had an extra EOF newline; verify the exact remote bytes after trimming only that artifact.
    known = {'terminal': '3a4f6546575a68e73e5b35b507dbd7dd2dda2cb0', 'engage': '461cecbb3f1691ce4f17e1f557d52614edefab70'}
    def git_blob(data): return hashlib.sha1(b'blob ' + str(len(data)).encode() + b'\0' + data).hexdigest()
    if git_blob(old_terminal) != known['terminal'] and old_terminal.endswith(b'\n'):
        old_terminal = old_terminal[:-1]
    if git_blob(old_terminal) != known['terminal']:
        raise SystemExit('RPG baseline does not match retrieved remote source')
    if git_blob(old_engage) != known['engage']:
        raise SystemExit('APS baseline does not match retrieved remote source')
    old_dir = build / 'old'
    old_dir.mkdir()
    old_terminal_path = old_dir / 'BreadRpgTerminal.java'; old_terminal_path.write_bytes(old_terminal)
    old_engage_path = old_dir / 'BreadApsEngage.java'; extracted(old_engage.decode(), old_engage_path)
    old_classes = build / 'old-classes'; old_classes.mkdir()
    old_compile = run([args.jdk / 'bin/javac', '--release', '17', '-proc:none', '-cp', classes, '-d', old_classes,
                       old_terminal_path, old_engage_path], evidence / 'baseline-javac.log')
    if old_compile.returncode:
        print(old_compile.stdout); raise SystemExit(old_compile.returncode)
    negatives = {}
    for mode, expected in [('delivery', 'ordinary RPG impact beyond 32 m'), ('era', 'ERA absorption must retain'), ('aps', 'repeated APS kill must not duplicate')]:
        result = run([args.jdk / 'bin/java', '-ea', '-cp', str(old_classes) + os.pathsep + str(classes),
                      'com.yourname.radaraddon.bread.fx.FeedbackChecks', mode], evidence / ('baseline-' + mode + '.log'))
        negatives[mode] = {'exitCode': result.returncode, 'expectedFailure': result.returncode != 0 and expected in result.stdout}
        print('Exact old source counterexample', mode, negatives[mode]['expectedFailure'])
    # A concrete TAOV regression: remove only the audience guard from the actual sender and
    # show that a list containing fake pilots / null listeners no longer completes safely.
    helper = BASE / 'bread/fx/BreadCombatEffects.java'
    guarded = helper.read_text()
    guard = '            if (!canReceive(player)) continue;'
    if guarded.count(guard) != 1: raise SystemExit('Missing/ambiguous production audience guard')
    mutation_dir = build / 'unguarded'
    mutation_dir.mkdir()
    mutation_source = mutation_dir / 'BreadCombatEffects.java'
    mutation_source.write_text(guarded.replace(guard, '', 1))
    mutation_classes = build / 'unguarded-classes'; mutation_classes.mkdir()
    mutation_compile = run([args.jdk / 'bin/javac', '--release', '17', '-proc:none', '-cp', classes,
                            '-d', mutation_classes, mutation_source], evidence / 'unguarded-javac.log')
    if mutation_compile.returncode:
        print(mutation_compile.stdout); raise SystemExit(mutation_compile.returncode)
    unguarded = run([args.jdk / 'bin/java', '-ea', '-cp', str(mutation_classes) + os.pathsep + str(classes),
                     'com.yourname.radaraddon.bread.fx.FeedbackChecks', 'audience'], evidence / 'unguarded-audience.log')
    guard_negative = unguarded.returncode != 0 and ('NullPointerException' in unguarded.stdout or 'send on invalid client connection' in unguarded.stdout)
    print('Removed audience guard counterexample', guard_negative)
    unchanged = all(digest(ROOT / p) == h for p, h in before.items())
    record = {
        'boundary': 'Engine/network/VS/damage-service facades; not game runtime. Complete real helper + both procedures + terminal/rules, exact production APS kill/playWorld methods.',
        'completeProductionFiles': PRODUCTION,
        'sourceSha256': before,
        'extractedMethods': signatures,
        'compileExit': compile_result.returncode,
        'behaviorExit': current.returncode,
        'negativeOldSource': negatives,
        'removedAudienceGuard': {'exitCode': unguarded.returncode, 'expectedFailure': guard_negative},
        'oldSourceGitBlobs': {'terminal': git_blob(old_terminal), 'engage': git_blob(old_engage)},
        'sourceUnchangedDuringVerification': unchanged,
        'notValidated': ['ForgeGradle reobf/seal', 'Real game networking/renderer/sound and VS/Create execution', 'Damage-service and ship transform internals'],
    }
    (evidence / 'command.json').write_text(json.dumps(list(map(str, command)), indent=2) + '\n')
    (evidence / 'result.json').write_text(json.dumps(record, indent=2) + '\n')
    raise SystemExit(0 if unchanged and guard_negative and all(r['expectedFailure'] for r in negatives.values()) else 1)


if __name__ == '__main__':
    main()
