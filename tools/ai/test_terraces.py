"""Run real contour, guide and ring code without Minecraft or access to saves."""
from pathlib import Path
import json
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
                        str(Path(__file__).with_name('terraces') / 'TerraceChecks.java')], check=True)
        subprocess.run(['java', '-Xmx256m', '-cp', d, PKG + '.TerraceChecks'], check=True)
