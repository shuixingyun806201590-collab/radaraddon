"""Compile and exercise the director camera against mapped 1.20.1 + project dependencies."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[3]
MODULE = ROOT / 'src/main/java/com/yourname/radaraddon/client'
TOOLS = Path(__file__).resolve().parent
CACHE = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle')) / 'caches'


def classpath(work, base):
    compile_cp = ROOT / 'build/director.cp'
    if compile_cp.exists():
        return os.pathsep.join([str(work), str(base), compile_cp.read_text(encoding='utf-8-sig').strip()])
    deps = [work, base, ROOT / 'libs/vs-core-api-2.3.jar']
    with ZipFile(ROOT / 'libs/_backup_vs23_valkyrienskies-120-2.3.0-beta.10.jar') as vs:
        dst = work / 'joml-primitives.jar'
        dst.write_bytes(vs.read('META-INF/jars/joml-primitives-1.10.0.jar'))
        deps.append(dst)
    ver = '1.20.1-47.2.0_mapped_official_1.20.1'
    deps.append(CACHE / f'forge_gradle/minecraft_user_repo/net/minecraftforge/forge/{ver}/forge-{ver}.jar')
    for dep in ('com.google.code.gson/gson/2.10', 'org.joml/joml/1.10.5', 'com.mojang/datafixerupper/6.0.8',
                'com.google.guava/guava/31.1-jre', 'it.unimi.dsi/fastutil/8.5.9', 'org.slf4j/slf4j-api/2.0.1',
                'org.apache.commons/commons-lang3/3.12.0', 'com.mojang/logging/1.1.1',
                'org.apache.logging.log4j/log4j-api/2.19.0', 'com.mojang/brigadier/1.1.8'):
        deps.append(next((CACHE / 'modules-2/files-2.1' / dep).glob('*/*.jar')))
    return os.pathsep.join(map(str, deps))


def run(base, mutate=False):
    with tempfile.TemporaryDirectory() as temp:
        work = Path(temp)
        cp = classpath(work, base)
        names = 'Json Lens Shot Plan Pose Sound Take Frame Actor Camera Hulls Body Life Timeline'
        sources = [MODULE / 'director' / f'Director{name}.java' for name in names.split()]
        sources += [MODULE / 'director' / f'Capture{name}.java'
                    for name in 'Actor Fields Event Transform Writer Frame'.split()]
        sources += [TOOLS / 'CameraSelfTest.java', TOOLS / 'TimelineSelfTest.java',
                    MODULE / 'vehcam/VehicleCamRules.java', MODULE.parent / 'director/NativeBreak.java',
                    MODULE.parent / 'director/DirectorWindow.java', TOOLS / 'AnchorWindowTest.java']
        if mutate:
            original = MODULE / 'director/DirectorCamera.java'
            bad = work / original.name
            bad.write_text(original.read_text(encoding='utf-8').replace('i < 5', 'i < 1'), encoding='utf-8')
            sources[sources.index(original)] = bad
        subprocess.run(['javac', '-J-Xmx384m', '-J-XX:ActiveProcessorCount=2', '-proc:none', '-encoding',
                        'UTF-8', '-cp', cp, '-d', work, *sources], check=True)
        subprocess.run(['java', '-Xmx160m', '-cp', cp, 'com.yourname.radaraddon.director.AnchorWindowTest'],
                       check=True, cwd=work)
        for case in ('CameraSelfTest', 'TimelineSelfTest'):
            subprocess.run(['java', '-Xmx256m', '-XX:ActiveProcessorCount=2', '-cp', cp,
                            'com.yourname.radaraddon.client.director.' + case, TOOLS.parent, work],
                           check=True, cwd=work)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', type=Path, default=ROOT / 'build/classes/java/main',
                        help='Compiled radaraddon classes for VS, camera and replay dependencies')
    parser.add_argument('--mutate', action='store_true', help='Replace five rays with one; should fail')
    args = parser.parse_args()
    try:
        run(args.base.resolve(), args.mutate)
    except subprocess.CalledProcessError as exc:
        raise SystemExit(exc.returncode) from None
