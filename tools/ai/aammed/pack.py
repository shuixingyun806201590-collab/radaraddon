"""Append the isolated driver to a copy of the production jar. Never deploy it."""
import os
from pathlib import Path
import runpy
import sys
from zipfile import ZipFile

here = Path(__file__).resolve().parent
root = here.parents[2]
out = root / 'build/aammed'
if len(sys.argv) != 2:
    raise SystemExit('python -B tools/ai/aammed/pack.py <sealed.jar>')
source = Path(sys.argv[1]).resolve(strict=True)
if source == out / 'check-aammed.jar':
    raise ValueError('Supply the sealed original')
with ZipFile(source) as jar:
    original = {entry.filename: entry.CRC for entry in jar.infolist()}
    if 'native-check-mode.txt' in original:
        raise ValueError('A test probe is already installed')
    for name in ('seal/f.dat', 'seal/p.dat', 'seal/r.dat', 'blockstates/medium_radar_d_rack.json',
                 'models/custom/air_rounds/medium_radar_a.obj', 'models/custom/air_rounds/medium_radar_d.obj',
                 'textures/block/air_rounds/medium_radar_a.png', 'textures/block/air_rounds/medium_radar_d.png'):
        if 'assets/radaraddon/' + name not in original:
            raise ValueError('Missing ' + name)
os.environ['JAVA_TOOL_OPTIONS'] = '-XX:ActiveProcessorCount=1 -Dfile.encoding=UTF-8'
build = runpy.run_path(str(root / 'tools/director/nativecheck/pack.py'))['build']
build.__globals__.update(HERE=here, PROBE=out)
build(source, 'aammed')
with ZipFile(out / 'check-aammed.jar') as jar:
    if any(jar.getinfo(name).CRC != crc for name, crc in original.items()):
        raise ValueError('Unexpected production entry change')
    jar.getinfo('com/yourname/radaraddon/medprobe/MediumProbe.class')
print('MEDPROBE_COPY verified', len(original), 'production entries')
