#!/usr/bin/env python3
"""Independent actual-Minecraft column review. Keep a frozen checkout of the pre-change baseline for --baseline-source.

No production substitutions, noise fixtures or Forge boot. Native runtime must provide a mapped Minecraft 1.20.1 jar and
all official dependencies. Baseline and candidate are compiled into independent directories and run in independent JVMs.
"""
from pathlib import Path
import argparse, hashlib, json, os, shutil, subprocess, sys
HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
REL = Path('src/main/java/com/yourname/radaraddon')
GROUPS = {
 'worldgen/continent': ['ContinentGuide','ContinentGuideBuilder','GuideMath','ContinentField','ContinentShaping',
  'ContinentTerrain','ContinentRegion','ContinentRegionDensity','ContinentWorldOverlay','ContinentTransitionSampler',
  'ContinentNativeColumns','ContinentNoiseChunk','ContinentNoStructures','NoiseChunkWrappedAccess'],
 'worldgen/zone': ['ZoneTerrain','ZoneDistanceTable','ZoneFieldConstants','TerrainWorldSnapshot','TerrainWorldScope'],
 'campaign': ['CampaignSingleZone'],
}
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def sources(root, candidate):
    files=[root/REL/group/(name+'.java') for group,names in GROUPS.items() for name in names]
    if candidate:
        for name in ['ContinentLake','ContinentLakeIndex','ContinentLakePlan','ContinentHydrologyBuilder',
                     'WonderLayout','WonderSite','WonderMassifs','WonderWilds','WonderColumn','WonderSurface',
                     'ContinentGenerationSurface','ContinentNaturalSurface']:
            p=root/REL/'worldgen/continent'/(name+'.java')
            if p.exists(): files.append(p)
    return files

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--runtime',type=Path,default=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime'))
    parser.add_argument('--jdk',type=Path)
    parser.add_argument('--baseline-source',type=Path)
    parser.add_argument('--freeze-ref',help='Create a baseline checkout from this local Git ref, without editing the working tree')
    parser.add_argument('--phase',choices=['baseline','legacy','v3','water','all'],default='all')
    parser.add_argument('--seeds',type=int,nargs='+',default=[12345,42])
    parser.add_argument('--rebuild-guide',action='store_true',help='For water phase, rebuild guide using native Minecraft ground before checking water')
    args=parser.parse_args()
    build=HERE/'build';build.mkdir(exist_ok=True)
    baseline=args.baseline_source or build/'baseline-source'
    packrel=Path('src/main/resources/radaraddon_packs/continent_terrain')
    if args.freeze_ref:
        baseline.mkdir(parents=True,exist_ok=True)
        paths=[p.relative_to(ROOT) for p in sources(ROOT,False)]
        tracked=subprocess.check_output(['git','ls-tree','-r','--name-only',args.freeze_ref,str(packrel)],cwd=ROOT,text=True).splitlines()
        for p in [*paths,*map(Path,tracked)]:
            target=baseline/p;target.parent.mkdir(parents=True,exist_ok=True)
            target.write_bytes(subprocess.check_output(['git','show',args.freeze_ref+':'+p.as_posix()],cwd=ROOT))
        (build/'baseline-ref.txt').write_text(subprocess.check_output(['git','rev-parse',args.freeze_ref],cwd=ROOT,text=True))
    runtime=args.runtime.resolve();jdk=args.jdk or Path((runtime/'jdk-home.txt').read_text().strip())
    cp=(runtime/'classpath.txt').read_text().strip()
    phases=['baseline','legacy','v3','water'] if args.phase=='all' else [args.phase]
    compiled=set();manifest={}
    for phase in phases:
        old=phase=='baseline';source=baseline if old else ROOT;tag='baseline' if old else 'candidate'
        target=build/(tag+'-classes');files=sources(source,not old)
        if tag not in compiled:
            if target.exists():shutil.rmtree(target)
            target.mkdir()
            manifest[tag]={str(p.relative_to(source)):sha(p) for p in files}
            subprocess.run([str(jdk/'bin/javac'),'-proc:none','-implicit:none','-encoding','UTF-8','--release','17','-cp',cp,
                            '-d',str(target),*map(str,files),str(HERE/'NativeDensityReview.java'),
                            *([] if old else [str(HERE/'NativeWaterReview.java')])],cwd=ROOT,check=True)
            compiled.add(tag)
        for seed in args.seeds:
            log=build/f'{phase}-{seed}.log'
            command=[str(jdk/'bin/java'),'-ea','-Xverify:all','-Xmx3g','-XX:ActiveProcessorCount=4','-cp',str(target)+os.pathsep+cp,
                     *(['NativeWaterReview'] if phase=='water' else ['NativeDensityReview',phase]),str(source/packrel),str(seed),str(build),*(['--rebuild-guide'] if phase=='water' and args.rebuild_guide else [])]
            with log.open('w') as out:
                result=subprocess.run(command,cwd=ROOT,stdout=out,stderr=subprocess.STDOUT)
            print(log.read_text()[-6000:],flush=True)
            if result.returncode:raise SystemExit(result.returncode)
            if phase=='legacy':
                a=build/f'baseline-{seed}.bin';b=build/f'legacy-{seed}.bin'
                if a.read_bytes()!=b.read_bytes():
                    data1=a.read_bytes();data2=b.read_bytes();first=next((i for i,(x,y) in enumerate(zip(data1,data2)) if x!=y),min(len(data1),len(data2)))
                    raise AssertionError(f'v2 native density/column mismatch seed={seed} first_byte={first}')
                print(f'LEGACY_PASS seed={seed} exact_bytes={a.stat().st_size} sha256={sha(a)}',flush=True)
        if manifest[tag]!={str(p.relative_to(source)):sha(p) for p in files}:raise AssertionError('Production sources changed during run; rerun changed phase')
    report={'runtime':'Minecraft 1.20.1 actual Mojmap','forgeStartup':False,'userArchipelagoPack':False,
            'phases':phases,'seeds':args.seeds,'sources':manifest,'javaHarnessSha256':sha(HERE/'NativeDensityReview.java'),'waterHarnessSha256':sha(HERE/'NativeWaterReview.java')}
    (build/f'manifest-{args.phase}.json').write_text(json.dumps(report,indent=2)+'\n')
    print('NATIVE_DENSITY_REVIEW_PASS',flush=True)
if __name__=='__main__':main()
