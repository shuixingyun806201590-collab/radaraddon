#!/usr/bin/env python3
"""Compile IFV8 production sources against genuine MC/Forge APIs.

Project facades are explicitly listed in evidence. No Minecraft or Forge classes
are generated. This is not a full ForgeGradle, VS, TAOV, CBC or game runtime test.
"""
import argparse
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
BASE = ROOT / 'src/main/java/com/yourname/radaraddon'


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--reference-command', type=Path,
                        default=HERE.parent / 'ifv8_combat_20261213/evidence/api-command.json',
                        help='Prior actual API compile command; supplies the same real dependency classpath and JDK')
    args = parser.parse_args()
    prior = json.loads(args.reference_command.read_text())
    javac = Path(prior[0])
    cp = prior[prior.index('-cp') + 1]
    jars = [Path(p) for p in cp.split(os.pathsep)]
    if not javac.is_file() or not all(p.is_file() for p in jars):
        raise SystemExit('Genuine JDK/MC/Forge dependencies unavailable; no substitute compilation')

    spec = importlib.util.spec_from_file_location('ifv_prior_facades', HERE.parent / 'ifv8_combat_20261213/compile_facades.py')
    facades = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(facades)
    facades.SOURCES = dict(facades.SOURCES)
    facades.SOURCES['campaign/soldier/SoldierMob'] = '''public abstract class SoldierMob extends net.minecraft.world.entity.PathfinderMob {
        public SoldierMob(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> t,net.minecraft.world.level.Level l){super(t,l);}
        public abstract int side();
    }'''
    facades.SOURCES['campaign/soldier/FriendlySoldier'] = '''public final class FriendlySoldier extends SoldierMob {
        public FriendlySoldier(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> t,net.minecraft.world.level.Level l){super(t,l);}
        public int side(){return SoldierSide.FRIENDLY;}
        public java.util.UUID owner(){return null;}
    }'''

    build = HERE / 'build/api'
    if build.exists():
        shutil.rmtree(build)
    build.mkdir(parents=True)
    empty = build / 'empty-sourcepath'; empty.mkdir()
    classes = build / 'classes'; classes.mkdir()
    facade_sources = facades.write(build / 'facades')
    production = sorted((BASE / 'ai/ground/ifv').glob('*.java'))
    production += [BASE / name for name in (
        'ai/ground/GroundRcwsGun.java', 'ai/ground/tac/GroundGunPort.java',
        'ai/ground/body/GroundTankSpawner.java', 'rcws/GunPodBallistics.java',
        'rcws/RcwsBallistics.java', 'campaign/soldier/SoldierSide.java')]
    # Exact chunk-grid traversal is production logic, never a true/false facade.
    chunk_line = BASE / 'ai/ground/ChunkLineLoaded.java'
    if chunk_line.is_file():
        production.append(chunk_line)
    before = {str(p.relative_to(ROOT)): digest(p) for p in production}
    command = [str(javac), '-proc:none', '-implicit:none', '--release', '17',
               '-encoding', 'UTF-8', '-sourcepath', str(empty), '-cp', cp, '-d', str(classes)]
    command += [str(p) for p in production + facade_sources]
    result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    evidence = HERE / 'evidence'; evidence.mkdir(exist_ok=True)
    log = evidence / 'api-javac.log'; log.write_text(result.stdout)
    after_ok = all(digest(ROOT / p) == sha for p, sha in before.items())
    record = {
        'scope': 'Genuine MC1.20.1/Forge47.2/JDK17 API compilation with explicit project signature facades; not a full native build',
        'compileExitCode': result.returncode, 'productionFileCount': len(production),
        'productionSources': before,
        'facadeBoundary': f'{len(facade_sources)-1} project signature facades plus optional Nullable annotation metadata; no generated MC/Forge types',
        'facades': {str(p.relative_to(build)): digest(p) for p in facade_sources},
        'dependencies': [{'path': str(p), 'sha256': digest(p)} for p in jars],
        'jdk': str(javac.parent.parent), 'unchangedDuringVerification': after_ok,
        'log': str(log.relative_to(HERE)), 'logSha256': digest(log),
        'fullBuild': 'NOT_RUN: prior exact environment attempt blocked by unavailable Gradle8.1.1 distribution/cache and network; no new environment evidence',
        'nativeGameplay': 'NOT_RUN',
    }
    (evidence / 'api-command.json').write_text(json.dumps(command, ensure_ascii=False, indent=2) + '\n')
    (evidence / 'api-result.json').write_text(json.dumps(record, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps({k: record[k] for k in ('compileExitCode', 'productionFileCount', 'facadeBoundary', 'unchangedDuringVerification')}, ensure_ascii=False))
    if result.returncode:
        print(result.stdout[:8000])
    raise SystemExit(0 if result.returncode == 0 and after_ok else 1)


if __name__ == '__main__':
    main()
