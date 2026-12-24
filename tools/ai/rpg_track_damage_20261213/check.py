#!/usr/bin/env python3
"""RPG block entry -> native track armor -> full native track BE/plates/unwind.

Uses genuine Minecraft geometry and NBT. World queries, VS pose, Create base,
effect emission and entity registration are explicit deterministic boundaries.
The giant master boundary observes routing; full giant dynamics are not tested.
This is not a game-runtime/renderer or network validation.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile

import boundaries

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
BASE = ROOT / 'src/main/java/com/yourname/radaraddon'
NATIVE = '''TrackBlockEntity TrackArmor GiantArmor TrackDamage TrackArmorBridge TrackShellScope TrackExplosionGuard TrackRowWatch
TrackPose TrackLoop TrackPlates TrackUnwind TrackChain TrackChainLayer TrackChainProbe TrackChainPbd TrackShoeChain TrackPegTrial
TrackBogie TrackSlackEnd WheelVec WheelFrame WheelTuning WheelCommand WheelSpec WheelTune WheelGround TrackLoopCache TrackBeltSpeed
CarTireMount TrackHydro TrackGearbox WheelContact WheelControlBus WheelControls GearSequencer LandingGearPose WheelColumnMemo WheelKind WheelHeightProbe'''.split()


def sha(data):
    return hashlib.sha256(data).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline-dir', type=Path, help='Pinned source root containing bread/ and vehicle/; replace only the three changed files')
    parser.add_argument('--output', type=Path)
    parser.add_argument('--keep-work', type=Path)
    parser.add_argument('--classpath',type=Path,help='Local Forge mapped Minecraft classpath file')
    parser.add_argument('--compile-only', action='store_true')
    args = parser.parse_args()
    ref = json.loads((HERE.parent / 'ifv8_combat_20261213/evidence/api-command.json').read_text())
    javac = Path(ref[0]); java = javac.with_name('java')
    cp = os.pathsep.join(p for p in ref[ref.index('-cp') + 1].split(os.pathsep)
                        if Path(p).is_file() and 'signatures' not in p and 'interface-only' not in p)
    if args.classpath:
        import shutil
        javac = shutil.which("javac")
        java = shutil.which("java")
        cp = os.pathsep.join(args.classpath.read_text(encoding="utf-8-sig").strip().splitlines())
    files = [BASE / 'bread/rpg/BreadRpgBlockBreak.java', BASE / 'bread/rpg/BreadRpgCell.java']
    files += [BASE / ('vehicle/wheel/' + n + '.java') for n in NATIVE]
    report = {'scope': __doc__.strip(), 'production_classes': len(files), 'production_sources': {},
              'baseline_dir': str(args.baseline_dir) if args.baseline_dir else None}
    temporary = tempfile.TemporaryDirectory(prefix='rpg-native-track-') if args.keep_work is None else None
    work = args.keep_work or Path(temporary.name)
    work.mkdir(parents=True, exist_ok=True)
    declarations = boundaries.write(work / 'boundary')
    report['boundaries'] = {str(p.relative_to(work)): sha(p.read_bytes()) for p in declarations}
    empty = work / 'empty'; empty.mkdir(exist_ok=True)
    classes = work / 'classes'; classes.mkdir(exist_ok=True)
    sources = []
    for p in files:
        selected = p
        if args.baseline_dir and p.name in ('BreadRpgBlockBreak.java', 'TrackArmor.java', 'GiantArmor.java'):
            selected = args.baseline_dir / p.relative_to(BASE)
        report['production_sources'][str(p.relative_to(ROOT))] = sha(selected.read_bytes())
        sources.append(selected)
    probes = sorted(HERE.glob('*Checks.java'))
    command = [str(javac), '--release', '17', '-proc:none', '-implicit:none', '-encoding', 'UTF-8',
               '-sourcepath', str(empty), '-cp', cp, '-d', str(classes)] + list(map(str, sources + declarations + probes))
    def run(args):
        # Keep the Forge classpath and all source paths out of the Windows command line.
        argfile = work / "compile.args"
        argfile.write_text("\n".join('"'+str(a).replace(chr(92),"/")+'"' for a in args[1:]),encoding="utf-8")
        return subprocess.run([args[0],"@"+str(argfile)],cwd=ROOT,capture_output=True,text=True,errors="replace")
    result = run(command)
    report['compile'] = {'exit': result.returncode, 'output': result.stdout + result.stderr}
    report['command'] = command
    print(report['compile']['output'], end='')
    report['checks'] = []
    if not result.returncode and not args.compile_only:
        for p in probes:
            result = run([str(java), '-ea', '-cp', str(classes) + os.pathsep + cp,
                                     'com.yourname.radaraddon.vehicle.wheel.' + p.stem])
            report['checks'].append({'suite': p.stem, 'exit': result.returncode, 'output': result.stdout + result.stderr})
            print(result.stdout + result.stderr, end='')
    report['sources_unchanged'] = all(sha(p.read_bytes()) == report['production_sources'][str(original.relative_to(ROOT))]
                                    for original, p in zip(files, sources))
    target = args.output or HERE / 'evidence' / ('baseline.json' if args.baseline_dir else 'result.json')
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    if temporary:
        temporary.cleanup()
    raise SystemExit(1 if report['compile']['exit'] or any(x['exit'] for x in report['checks']) or not report['sources_unchanged'] else 0)


if __name__ == '__main__':
    main()
