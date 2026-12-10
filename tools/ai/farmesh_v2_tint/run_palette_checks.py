#!/usr/bin/env python3
"""Run tint palette/codec behavior using explicitly supplied compiled production classes and real dedicated-exported biome descriptors."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--runtime', required=True, type=Path)
    parser.add_argument('--production-classes', required=True, type=Path)
    parser.add_argument('--biomes', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    output = args.output.resolve(); output.mkdir(parents=True, exist_ok=True)
    classes = output / 'classes'; classes.mkdir(exist_ok=True)
    production = args.production_classes.resolve(); biomes = args.biomes.resolve()
    runtime_cp = (args.runtime.resolve() / 'classpath.txt').read_text().strip()
    classpath = str(production) + ':' + runtime_cp
    source = HERE / 'TintPaletteChecks.java'
    helper = ROOT / 'src/main/java/com/yourname/radaraddon/dhground/DhGroundObjectBiomeTint.java'
    names = ['Capture', 'Snapshot', 'Chunk', 'Codec', 'Material', 'ColumnData', 'LightSnapshot']
    inputs = [source, helper, biomes] + [production / ('com/yourname/radaraddon/dhground/DhGroundObject' + name + '.class') for name in names]
    (output / 'input-sha256.txt').write_text(''.join(f'{hashlib.sha256(path.read_bytes()).hexdigest()}  {path}\n' for path in inputs))
    commands = [
        ('compile', ['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-source', '17', '-target', '17', '-Xlint:-options', '-proc:none', '-encoding', 'UTF-8', '-cp', classpath, '-d', str(classes), str(helper), str(source)]),
        ('checks', ['java', '-ea', '-Xmx768m', '-XX:ActiveProcessorCount=4', '-cp', str(classes) + ':' + classpath, 'com.yourname.radaraddon.dhground.TintPaletteChecks', str(biomes)]),
    ]
    for label, command in commands:
        result = subprocess.run(command, cwd=output, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        text = 'command=' + json.dumps(command) + '\nexit_code=' + str(result.returncode) + '\n' + result.stdout
        (output / (label + '.txt')).write_text(text)
        print(result.stdout, end='', flush=True)
        if result.returncode: raise SystemExit(result.returncode)
        if label == 'compile':
            loaded = classes / 'com/yourname/radaraddon/dhground/DhGroundObjectBiomeTint.class'
            with (output / 'input-sha256.txt').open('a') as log:
                log.write(f'{hashlib.sha256(loaded.read_bytes()).hexdigest()}  {loaded}\n')


if __name__ == '__main__': main()
