#!/usr/bin/env python3
"""Current shared cache/road sampler against genuine cf8d5b08dc13 road implementation."""
from pathlib import Path
import argparse
import hashlib
import os
import subprocess
import tempfile

ROOT=Path(__file__).resolve().parents[3]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
HERE=Path(__file__).resolve().parent


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--bench-only',action='store_true');parser.add_argument('--checks-only',action='store_true');args=parser.parse_args()
    cp=(ROOT/'build/ammo-height-review/classpath.txt').read_text(encoding='utf-8').strip()
    products=[SRC/name for name in ['worldgen/continent/ContinentNativeColumns.java','campaign/CampaignRoadNoise.java','campaign/road/RoadTerrain.java','campaign/road/RoadHeights.java']]
    hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in products}
    before=subprocess.check_output(['git','-C',str(ROOT),'show','cf8d5b08dc13:src/main/java/com/yourname/radaraddon/campaign/CampaignRoadNoise.java'],text=True,encoding='utf-8')
    assert 'generator.getBaseColumn(' in before
    with tempfile.TemporaryDirectory(prefix='road-height-review-') as td:
        work=Path(td);baseline=work/'CampaignRoadNoiseBefore.java';baseline.write_text(before.replace('CampaignRoadNoise','CampaignRoadNoiseBefore'),encoding='utf-8')
        classes=work/'classes';classes.mkdir()
        sources=[*products,baseline,HERE/'RoadHeightCacheReview.java']
        subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-encoding','UTF-8','-proc:none','-cp',cp,'-d',str(classes),*map(str,sources)],check=True)
        subprocess.run(['java','-ea','-Xmx2g','-XX:ActiveProcessorCount=2','-cp',str(classes)+os.pathsep+cp,'RoadHeightCacheReview']+(['--bench-only'] if args.bench_only else [])+(['--checks-only'] if args.checks_only else []),check=True)
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in products},'Product changed during review'


if __name__=='__main__':main()
