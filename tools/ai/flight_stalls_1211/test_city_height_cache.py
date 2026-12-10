#!/usr/bin/env python3
"""Compile actual city entry/helper and shared cache; test standalone MC height semantics/8-grid cost."""
from pathlib import Path
import hashlib
import os
import subprocess
import tempfile

ROOT=Path(__file__).resolve().parents[3]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
HERE=Path(__file__).resolve().parent

def run(args):
    result=subprocess.run(args)
    if result.returncode:raise SystemExit(result.returncode)

def main():
    cp=(ROOT/'build/ammo-height-review/classpath.txt').read_text(encoding='utf-8').strip()
    products=[SRC/name for name in ['worldgen/continent/ContinentNativeColumns.java','campaign/CampaignCityNoise.java','campaign/CampaignCities.java']]
    hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in products}
    source=products[1].read_text(encoding='utf-8')
    assert source.index('!VS2ReflectionHelper.isLiveMinecraftLevel(level)')<source.index('AmmoVanillaHeightCapture.tryCapture(level)')<source.index('new CampaignCityNoise(')
    assert '!level.getServer().isSameThread()' in source and 'if (rivers && terrain == null) return null;' in source
    assert 'new ContinentNativeColumns(settings, RandomState.create(settings, noises, seed), height, false)' in source
    print('STATIC capture live-level/main-thread/approved-recipe/overworld snapshot gates checked; no live Level fixture',flush=True)
    with tempfile.TemporaryDirectory(prefix='city-height-review-') as td:
        classes=Path(td)/'classes';classes.mkdir()
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-encoding','UTF-8','-proc:none','-cp',cp,'-d',str(classes),*map(str,products),str(HERE/'CityHeightCacheReview.java'),str(ROOT/'tools/ai/islands_transition_review/PrivateTerrainFixture.java')])
        run(['java','-ea','-Xmx2g','-XX:ActiveProcessorCount=2','-cp',str(classes)+os.pathsep+cp,'CityHeightCacheReview',str(ROOT/'src/main/resources/radaraddon_packs/continent_terrain')])
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in products},'Product changed during review'

if __name__=='__main__':main()
