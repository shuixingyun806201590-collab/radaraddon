#!/usr/bin/env python3
"""Compile current production sampler and exact HEAD baseline against the real mapped Forge runtime."""
from pathlib import Path
import argparse
import hashlib
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--before-ref', default='a5704da9570e29cc4bf2e2f9b7c8fae75fa4cf99', help='Pre-cache source revision; must contain the genuine generator.getBaseHeight path.')
    args = parser.parse_args()
    cp = (ROOT / 'build/ammo-height-review/classpath.txt').read_text(encoding='utf-8').strip()
    products = [SRC / name for name in ['munition/terrain/AmmoVanillaHeightColumn.java', 'munition/terrain/AmmoVanillaHeightSampler.java', 'worldgen/continent/ContinentNativeColumns.java']]
    hashes = {str(p): hashlib.sha256(p.read_bytes()).hexdigest() for p in products}
    baseline = subprocess.check_output(['git', '-C', str(ROOT), 'rev-parse', args.before_ref], text=True).strip()
    print('BASELINE ' + baseline, flush=True)
    with tempfile.TemporaryDirectory(prefix='ammo-native-review-') as td:
        folder = Path(td)
        sources = list(products)
        for name in ['AmmoVanillaHeightColumn', 'AmmoVanillaHeightSampler']:
            content = subprocess.check_output(['git', '-C', str(ROOT), 'show', baseline + ':src/main/java/com/yourname/radaraddon/munition/terrain/' + name + '.java'], text=True, encoding='utf-8')
            if name == 'AmmoVanillaHeightColumn':
                assert 'sampler.generator.getBaseHeight(' in content, 'Baseline no longer exercises the original generator path'
            for old in ['AmmoVanillaHeightColumn', 'AmmoVanillaHeightSampler']:
                content = content.replace(old, old + 'Before')
            file = folder / (name + 'Before.java')
            file.write_text(content, encoding='utf-8')
            sources.append(file)
        sources += [HERE / 'AmmoHeightCacheReview.java', ROOT / 'tools/ai/islands_transition_review/PrivateTerrainFixture.java']
        output = folder / 'classes'
        output.mkdir()
        subprocess.run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-source', '17', '-target', '17', '-encoding', 'UTF-8', '-proc:none', '-cp', cp, '-d', str(output), *map(str, sources)], check=True)
        subprocess.run(['java', '-ea', '-Xmx2g', '-XX:ActiveProcessorCount=2', '-cp', str(output) + os.pathsep + cp, 'AmmoHeightCacheReview', str(ROOT / 'src/main/resources/radaraddon_packs/continent_terrain')], check=True)
    assert hashes == {str(p): hashlib.sha256(p.read_bytes()).hexdigest() for p in products}, 'Production sources changed while testing'


if __name__ == '__main__':
    main()
