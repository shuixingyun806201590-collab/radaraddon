"""Run real contour, guide and ring code without Minecraft or access to saves."""
from pathlib import Path
import json
import os
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java'
ASSETS = ROOT / 'src/main/resources/assets/radaraddon'
PKG = 'com.yourname.radaraddon.worldgen.continent'
TERRAIN = SRC / PKG.replace('.', '/')


def models():
    names = re.findall(r'add\(registry, "(\w+)", Blocks\.', (TERRAIN / 'TerracePalette.java').read_text('utf8'))
    assert len(set(names)) == len(names) == 23
    for name in names:
        path = ASSETS / f'blockstates/terrace_{name}.json'
        variants = json.loads(path.read_text('utf8'))['variants']
        assert set(variants) == {f'layers={n}' for n in range(1, 8)}
        for n in range(1, 8):
            key = variants[f'layers={n}']['model'].split(':')[1]
            block = json.loads((ASSETS / f'models/{key}.json').read_text('utf8'))
            parent = block['parent'].split(':')[1]
            model = json.loads((ASSETS / f'models/{parent}.json').read_text('utf8'))
            # Map and LOD sampling must see just the surface, never a dirt side or overlay.
            tops = [face for box in model['elements'] for face in box['faces'].values()
                    if face.get('cullface') == 'up']
            assert len(tops) == 1 and tops[0] is model['elements'][0]['faces']['up']
            assert tops[0]['texture'] == '#up' and tops[0]['uv'] == [0, 0, 16, 16]
            assert tops[0].get('tintindex') == (0 if name == 'grass_block' else None)
            if name == 'grass_block':
                assert block['textures']['up'] == 'minecraft:block/grass_block_top'
            for box in model['elements']:
                assert box['to'] == [16, 2*n, 16] and box['from'] == [0, 0, 0]
                assert box['faces']['north']['uv'] == [0, 0, 16, 2*n]
                for face in box['faces'].values():
                    assert face['texture'].removeprefix('#') in block['textures']
    print('PASS 23 materials x 7 baked models, shared by dry and waterlogged variants')


if __name__ == '__main__':
    models()
    with tempfile.TemporaryDirectory(prefix='terraces-') as d:
        subprocess.run(['javac', '-encoding', 'UTF-8', '-sourcepath', str(SRC), '-d', d,
                        str(Path(__file__).with_name('terraces') / 'TerraceChecks.java'),
                        str(Path(__file__).with_name('terraces') / 'ForestChecks.java'),
                        str(Path(__file__).with_name('terraces') / 'BankChecks.java'),
                        str(Path(__file__).with_name('terraces') / 'WildlandChecks.java'),
                        str(Path(__file__).with_name('terraces') / 'ArtisanChecks.java')], check=True)
        subprocess.run(['java', '-Xmx256m', '-cp', d, PKG + '.TerraceChecks'], check=True)
        subprocess.run(['java', '-Xmx256m', '-cp', d, PKG + '.ForestChecks'], check=True)
        for test in ('BankChecks', 'WildlandChecks'):
            subprocess.run(['java', '-Xmx256m', '-cp', d, PKG + '.' + test], check=True)
        cp = os.pathsep.join((d, str(SRC.parent / 'resources')))
        subprocess.run(['java', '-Xmx256m', '-cp', cp, PKG + '.ArtisanChecks'], check=True)
