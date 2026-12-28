"""Map only the five TK-017 subscribers/helpers. Attach them to an isolated copy."""
import hashlib
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

out = Path('build/bionic-t6').resolve()
out.mkdir(parents=True, exist_ok=True)
mapped = out/'probes.jar'
prefix = 'com/yourname/radaraddon/'
names = {prefix + path + '.class' for path in (
    'campaign/BionicProbe', 'campaign/client/BionicMapProbe',
    'limb/BionicGunsTest', 'campaign/soldier/BionicRadioTest', 'client/screen/BionicClientProbe')}


def prepare(base, classes):
    cp = (base/'director.cp').read_text('utf-8-sig').strip()
    renamer = Path.home()/'.gradle/caches/forge_gradle/maven_downloader/net/minecraftforge/renamer/2.0.4/renamer-2.0.4-all.jar'
    with tempfile.TemporaryDirectory(dir=out) as directory:
        tmp = Path(directory)
        with ZipFile(tmp/'probe.jar', 'w') as z:
            for name in sorted(names):
                z.write(classes/name, name)
        with ZipFile(tmp/'project.jar', 'w') as z:
            repo = base/'classes/java/main'
            for part in ('campaign', 'limb', 'crane', 'ai/ground'):
                for f in (repo/prefix/part).rglob('*.class'):
                    z.write(f, f.relative_to(repo).as_posix())
        args = ['-Xmx455m', '-XX:ActiveProcessorCount=1', '-cp', renamer, 'net.minecraftforge.renamer.Main',
                '--input', tmp/'probe.jar', '--output', tmp/'mapped.jar', '--names', base/'reobfJar/mappings.tsrg',
                '--lib', tmp/'project.jar']
        for lib in cp.split(';'):
            if Path(lib).is_file() and ('mapped_official' in lib or 'forge-' in lib and '1.20.1' in lib):
                args.extend(['--lib', lib])
        (tmp/'args').write_text('\n'.join('"'+str(x).replace(chr(92), '/')+'"' for x in args), encoding='utf8')
        with (out/'mapping.log').open('wb') as log:
            subprocess.run(['java', '@args'], cwd=tmp, stdout=log, stderr=subprocess.STDOUT, check=True)
        shutil.copyfile(tmp/'mapped.jar', mapped)
        print(mapped)


def attach(src, digest, combat=False):
    if hashlib.sha256(src.read_bytes()).hexdigest().upper() != digest.upper():
        raise ValueError('Candidate SHA256 mismatch')
    dest = out/'check-bionic-t6.jar'
    with ZipFile(mapped) as probe, ZipFile(src) as production:
        assert {n for n in probe.namelist() if n.endswith('.class')} == names
        assert not names.intersection(production.namelist())
        shutil.copyfile(src, dest)
        with ZipFile(dest, 'a', ZIP_DEFLATED) as z:
            for n in sorted(names):
                z.writestr(n, probe.read(n))
            if combat:
                z.writestr(prefix+'campaign/combat-only.txt','isolated combat scene')
        with ZipFile(dest) as test:
            assert set(test.namelist())-names-{prefix+"campaign/combat-only.txt"} == set(production.namelist())
            assert all(test.getinfo(i.filename).CRC == i.CRC for i in production.infolist())
            assert test.testzip() is None
        print('Verified original entries and five test-only classes', dest)


if __name__ == '__main__':
    mode, arg, value = sys.argv[1:]
    if mode == 'map':
        prepare(Path(arg).resolve(), Path(value))
    elif mode in ('attach','combat'):
        attach(Path(arg), value, mode=='combat')
    else:
        raise ValueError('map <Forge build directory with director.cp> <classes> | attach|combat <candidate.jar> <SHA256>')
