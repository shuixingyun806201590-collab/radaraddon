#!/usr/bin/env python3
"""Actual pure Java hydrology classes; the unused world-installation bridge is a transparent fixture."""
from pathlib import Path
import hashlib, json, os, subprocess, sys, tempfile
root=Path(__file__).resolve().parents[4]
package=root/'src/main/java/com/yourname/radaraddon'
jdk=Path(os.environ.get('TERRAIN_JDK','/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2'))
build=Path(__file__).with_name('build'); build.mkdir(exist_ok=True)
seeds=sys.argv[1:] or ['12345','42','-174']
def sha(path): return hashlib.sha256(path.read_bytes()).hexdigest()
with tempfile.TemporaryDirectory(prefix='continent-hydrology-') as temp:
    temp=Path(temp); bridge=temp/'ContinentTerrain.java'
    bridge.write_text('package com.yourname.radaraddon.worldgen.continent; public final class ContinentTerrain { public static void set(ContinentGuide g) {} }\n')
    names=['ContinentGuide','ContinentGuideBuilder','ContinentShaping','GuideMath','ContinentLake','ContinentLakeIndex','ContinentLakePlan','ContinentHydrologyBuilder','ContinentCountryside','EstuaryRoute']
    files=[package/'worldgen/continent'/f'{n}.java' for n in names]
    files += [package/'campaign/CampaignSingleZone.java',package/'worldgen/zone/ZoneFieldConstants.java',Path(__file__).with_name('GuideHydrologyChecks.java')]
    before={str(p.relative_to(root)):sha(p) for p in files}
    compiled=subprocess.run([str(jdk/'bin/javac'),'--release','17','-encoding','UTF-8','-d',str(temp/'classes'),*map(str,files),str(bridge)],
                            stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    (build/'compile.log').write_text(compiled.stdout); print(compiled.stdout,end='')
    compiled.check_returncode()
    tested=subprocess.run([str(jdk/'bin/java'),'-Xmx4g','-XX:ActiveProcessorCount=4','-cp',str(temp/'classes'),
                           'com.yourname.radaraddon.worldgen.continent.GuideHydrologyChecks',*seeds],
                          stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    (build/'checks.log').write_text(tested.stdout); print(tested.stdout,end='')
    unchanged=before=={str(p.relative_to(root)):sha(p) for p in files}
    (build/'manifest.json').write_text(json.dumps({'javaRelease':17,'seeds':seeds,'sources':before,
        'sourcesUnchangedDuringRun':unchanged,'minecraftRuntime':False,'syntheticGroundFixture':True,
        'worldInstallationBridge':bridge.read_text(),'exitCode':tested.returncode},indent=2)+'\n')
    if not unchanged: raise AssertionError('Production/harness source changed during the run')
    tested.check_returncode()
