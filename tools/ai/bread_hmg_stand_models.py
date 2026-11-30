"""Split the six repository-native HMG stand models without changing any faces or UVs."""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/radaraddon'
STANDS = [f'heavymachinegun{family}stand{height}'
          for family in ('', '_2', '_3') for height in ('low', 'high')]


def parts(name):
    block = json.loads((ASSETS / f'models/block/{name}.json').read_text(encoding='utf-8'))
    source = json.loads((ASSETS / ('models/' + block['parent'].split(':')[1] + '.json')).read_text(encoding='utf-8'))
    groups = {g['name']: g['children'] for g in source['groups']}
    assert set(groups) == {'机枪', '弹药箱', '支座'}, name
    indices = sum(groups.values(), [])
    assert sorted(indices) == list(range(len(source['elements']))), name
    for part, group in [('gun', '机枪'), ('box', '弹药箱'), ('stand', '支座')]:
        doc = {k: v for k, v in source.items() if k not in ('groups', 'elements', 'display')}
        doc['elements'] = [source['elements'][i] for i in groups[group]]
        doc['textures'] = dict(block['textures'])
        doc['render_type'] = block.get('render_type', 'solid')
        for element in doc['elements']:
            for face in element['faces'].values():
                key = face['texture'].removeprefix('#')
                tex = doc['textures'][key]
                assert (ASSETS / ('textures/' + tex.split(':')[1] + '.png')).is_file(), (name, tex)
        yield ASSETS / f'models/block/{name}_{part}.json', doc


def main():
    check = '--check' in sys.argv
    for name in STANDS:
        for path, doc in parts(name):
            if check:
                assert json.loads(path.read_text(encoding='utf-8')) == doc, path
            else:
                path.write_text(json.dumps(doc, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print('HMG stands: 18 parts, complete face/UV coverage, all texture references OK')


if __name__ == '__main__':
    main()
