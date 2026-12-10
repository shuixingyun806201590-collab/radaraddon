#!/usr/bin/env python3
"""Final actual-production regional router verification on official MC 1.20.1; no user islands-pack claim."""
import argparse
import hashlib
import subprocess
from pathlib import Path

ROOT=Path(__file__).resolve().parents[3]
HERE=Path(__file__).resolve().parent
SRC=ROOT/"src/main/java/com/yourname/radaraddon"
GROUPS={
"worldgen/zone":["ZoneDistanceTable","ZoneFieldConstants","ZoneTerrain","TerrainWorldSnapshot","TerrainWorldScope"],
"worldgen/continent":["ContinentGuide","ContinentGuideBuilder","ContinentField","ContinentTerrain","ContinentShaping","GuideMath","GapFill","ContinentRegion","ContinentRegionDensity","ContinentTransitionSampler","ContinentWorldOverlay","ContinentNativeColumns","ContinentNoiseChunk","ContinentNoStructures"],
"campaign":["CampaignSingleZone"]}
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument("--runtime",type=Path,required=True);p.add_argument("--output",type=Path,required=True);p.add_argument("--native-cache",action="store_true");p.add_argument("--native-integration",action="store_true")
 a=p.parse_args();out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);classes=out/"classes";classes.mkdir(exist_ok=True)
 cp=(a.runtime/"classpath.txt").read_text().strip()
 sources=[SRC/group/(name+".java") for group,names in GROUPS.items() for name in names]+[HERE/"PrivateTerrainFixture.java",HERE/"ProductionTransitionReview.java",HERE/"NativeHeightCacheReview.java",HERE/"NativeSamplerIntegrationReview.java"]
 def fingerprints():return {str(path.relative_to(ROOT)):hashlib.sha256(path.read_bytes()).hexdigest() for path in sources}
 checked_sources=fingerprints()
 (out/"sources-sha256.txt").write_text("".join(digest+"  "+name+"\n" for name,digest in checked_sources.items()))
 compiled=subprocess.run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-source","17","-target","17","-Xlint:-options","-encoding","UTF-8","-proc:none","-cp",cp,"-d",str(classes),*map(str,sources)],cwd=ROOT,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
 (out/"compile.txt").write_text(compiled.stdout);print(compiled.stdout,end="",flush=True)
 if compiled.returncode:raise SystemExit(compiled.returncode)
 if fingerprints()!=checked_sources:raise SystemExit("Production/test source changed during compilation; rerun after owner freezes it")
 cp=str(classes)+":"+cp;(out/"classpath.txt").write_text(cp)
 main_class="NativeSamplerIntegrationReview" if a.native_integration else "NativeHeightCacheReview" if a.native_cache else "ProductionTransitionReview"
 command=["java","-ea","-Xmx2g","-XX:ActiveProcessorCount=8","-cp",cp,main_class,str(ROOT/"src/main/resources/radaraddon_packs/continent_terrain"),str(a.runtime/"out12345/guide.bin"),str(out)]
 with (out/"checks.txt").open("w") as log:
  process=subprocess.Popen(command,cwd=ROOT,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
  for line in process.stdout:log.write(line);log.flush();print(line,end="",flush=True)
  code=process.wait()
 if fingerprints()!=checked_sources:raise SystemExit("Production/test source changed during execution; this run is not final evidence")
 raise SystemExit(code)
if __name__=="__main__":main()

