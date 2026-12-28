"""Java 17 offline WonderSurvey. Input is the mapped main compile classpath (one path-separated line)."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
DH = ROOT / 'src/main/java/com/yourname/radaraddon/dhground'


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('classpath', type=Path, help='Gradle main compile classpath exported as text')
    args.add_argument('--classes', type=Path, default=ROOT / 'build/classes/java/main')
    args.add_argument('--guide', type=Path, help='optional offline scratch guide, created if absent')
    options = args.parse_args()
    cp = os.pathsep.join([str(options.classes.resolve()), options.classpath.read_text(encoding='utf-8-sig').strip()])
    if not (options.classes / 'com/yourname/radaraddon/worldgen/continent/WonderMesh.class').is_file():
        args.error('compile main sources first')
    fmt = re.search(r'int FORMAT = (\d+);', (DH / 'DhGroundNetwork.java').read_text(encoding='utf-8'))[1]
    with tempfile.TemporaryDirectory(prefix='wondermesh-') as temp:
        work = Path(temp)
        # Forge's channel registration requires a transformed EventBus. Only replace that boundary.
        # Use the real compiled DhGroundTilesPacket encoder/decoder and current FORMAT.
        stub = work / 'DhGroundNetwork.java'
        stub.write_text('package com.yourname.radaraddon.dhground; public final class DhGroundNetwork {'
                        'static boolean sameFormat(int f,String what){return f==' + fmt + ';}}', encoding='utf-8')
        sources = [*sorted(HERE.glob('*.java')), HERE.parent / 'terr2/ContinentBench.java', stub]
        def run(exe, params):
            argfile = work / (exe + '.args')
            argfile.write_text('\n'.join('"' + str(s).replace('\\', '/') + '"' for s in params), encoding='utf-8')
            subprocess.run([exe, '@' + argfile.name], cwd=work, check=True)
        run('javac', ['-proc:none', '-encoding', 'UTF-8', '-cp', cp, '-d', work, *sources])
        run('java', ['-Xmx700m', '-XX:ActiveProcessorCount=2', '-Dfile.encoding=UTF-8',
                     '-cp', str(work)+os.pathsep+cp, 'WonderSurvey',
                     *([options.guide.resolve()] if options.guide else [])])


if __name__ == '__main__':
    main()
