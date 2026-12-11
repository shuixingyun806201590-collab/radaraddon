#!/usr/bin/env python3
"""Compile the actual sampler against native MC; patch only the exact accessor bridge."""
from pathlib import Path
import hashlib, json, os, subprocess, sys, zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
RUNTIME = Path(os.environ.get('SEAD_TEST_RUNTIME', '/workspace/scratch/723b5641ed0e/weather-perf-runtime'))
JDK = Path(os.environ.get('SEAD_TEST_JDK', '/workspace/scratch/723b5641ed0e/weather-build-runtime/jdk-17.0.21.1+2'))
ASM = Path(os.environ.get('SEAD_TEST_ASM', '/workspace/scratch/723b5641ed0e/weather-build-runtime/gradle-8.1.1/lib/asm-9.4.jar'))
BUILD = HERE / 'build'
CLASSES = BUILD / 'classes'
PRODUCTS = [SRC / ('worldgen/continent/' + x + '.java') for x in ['ContinentNativeColumns', 'ContinentNoiseChunk', 'ContinentNoStructures', 'NoiseChunkWrappedAccess']]

def run(args):
    subprocess.run([str(x) for x in args], check=True, cwd=ROOT)

def main():
    CLASSES.mkdir(parents=True, exist_ok=True)
    mc = RUNTIME / 'client-mojmap-1.20.1.jar'
    jars = [mc, ASM, *sorted((RUNTIME / 'libraries').rglob('*.jar'))]
    cp = os.pathsep.join(map(str, jars))
    road_mode='--road' in sys.argv
    products=list(PRODUCTS)
    extra=[]
    if road_mode:
        products += [SRC/('worldgen/continent/'+x+'.java') for x in ['ContinentField','ContinentGuide','ContinentGuideBuilder','ContinentRegion','ContinentRegionDensity','ContinentShaping','ContinentTerrain','ContinentTransitionSampler','ContinentWorldOverlay','ContinentSurface','GuideMath']]
        products += [SRC/('worldgen/zone/'+x+'.java') for x in ['TerrainWorldSnapshot','TerrainWorldScope','ZoneDistanceTable','ZoneFieldConstants','ZoneTerrain']]
        products += [SRC/('campaign/'+x+'.java') for x in ['CampaignSingleZone','CampaignRoadNoise','road/RoadTerrain','road/RoadArea','road/RoadHeights','road/RoadParams','road/RoadColumnMemo']]
        generated=BUILD/'generated';generated.mkdir(exist_ok=True)
        baseline=HERE/'baseline'
        evidence=json.loads((baseline/'provenance.json').read_text())
        for filename,wanted in evidence['files'].items():
            data=(baseline/filename).read_bytes()
            actual=hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()
            assert actual==wanted, f'Frozen source blob mismatch: {filename}'
        for source,name,replacements in [
            (baseline/'ContinentNativeColumns.java','ContinentNativeColumnsBefore',{'ContinentNativeColumns':'ContinentNativeColumnsBefore'}),
            (baseline/'CampaignRoadNoise.java','CampaignRoadNoiseBefore',{'CampaignRoadNoise':'CampaignRoadNoiseBefore','ContinentNativeColumns':'ContinentNativeColumnsBefore'})]:
            text=source.read_text()
            for old,new in replacements.items():text=text.replace(old,new)
            p=generated/(name+'.java');p.write_text(text);extra.append(p)
        # Only the unused live-world capture helper is a fail-fast linking fixture.
        link={
          'AmmoVanillaHeightCapture':'public final class AmmoVanillaHeightCapture { public record Captured(Object column) {} public static Captured tryCapture(net.minecraft.server.level.ServerLevel level) { throw new AssertionError("live capture must not run in detached constructor test"); } }',
          'AmmoVanillaHeightColumn':'public final class AmmoVanillaHeightColumn { public com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot terrainSnapshot() { throw new AssertionError("capture link fixture cannot sample"); } }'}
        for name,body in link.items():
            p=generated/(name+'.java');p.write_text('package com.yourname.radaraddon.munition.terrain;\n'+body+'\n');extra.append(p)
        extra += [ROOT/'tools/ai/islands_transition_review/PrivateTerrainFixture.java',HERE/'RoadEntryReview.java']
    hashes = {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in products}
    run([JDK/'bin/javac','-proc:none','-encoding','UTF-8','-cp',cp,'-d',CLASSES,HERE/'NoiseAccessorBridge.java'])
    original = BUILD/'NoiseChunk.original.class'
    with zipfile.ZipFile(mc) as z: original.write_bytes(z.read('net/minecraft/world/level/levelgen/NoiseChunk.class'))
    target=CLASSES/'net/minecraft/world/level/levelgen/NoiseChunk.class'; target.parent.mkdir(parents=True,exist_ok=True)
    run([JDK/'bin/java','-cp',str(CLASSES)+os.pathsep+cp,'NoiseAccessorBridge',original,target])
    run([JDK/'bin/javac','-proc:none','-implicit:none','-encoding','UTF-8','--release','17','-cp',str(CLASSES)+os.pathsep+cp,'-d',CLASSES,*products,*extra,HERE/'SingleCellReview.java'])
    (BUILD/'source-hashes.json').write_text(json.dumps(hashes,indent=2)+'\n')
    args=[arg for arg in sys.argv[1:] if arg!='--road']
    main_class='RoadEntryReview' if road_mode else 'com.yourname.radaraddon.worldgen.continent.SingleCellReview'
    if road_mode:args.insert(0,str(ROOT/'src/main/resources/radaraddon_packs/continent_terrain'))
    run([JDK/'bin/java','-ea','-Xverify:all','-Xmx2g','-XX:ActiveProcessorCount=2','-cp',str(CLASSES)+os.pathsep+cp,main_class,*args])
    assert hashes == {str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in products}, 'Production sources changed during independent run'
    print('PASS production source hashes unchanged during review',flush=True)

if __name__ == '__main__': main()
