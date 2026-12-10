#!/usr/bin/env python3
"""Actual Minecraft client color-map reload and production material resolution against dedicated-server output."""
import argparse, base64, shutil, subprocess, zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[3]
HERE=Path(__file__).resolve().parent
P=Path('src/main/java/com/yourname/radaraddon/dhground')

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--runtime',required=True,type=Path)
    parser.add_argument('--exported',required=True,type=Path)
    parser.add_argument('--output',required=True,type=Path)
    parser.add_argument('--before-source',type=Path)
    parser.add_argument('--stb-dir',type=Path,default=ROOT.parent/'farmesh-v2-tint-dependencies')
    args=parser.parse_args();out=args.output.resolve();out.mkdir(parents=True,exist_ok=True);classes=out/'classes';classes.mkdir(exist_ok=True)
    exported=args.exported.resolve()
    if not (exported/'captured-tint.bin').exists() and (exported/'captured-tint.bin.b64').exists():
        unpacked=out/'exported';unpacked.mkdir(exist_ok=True)
        (unpacked/'captured-tint.bin').write_bytes(base64.b64decode((exported/'captured-tint.bin.b64').read_bytes()))
        shutil.copyfile(exported/'captured-biomes.json',unpacked/'captured-biomes.json');exported=unpacked
    sources=[ROOT/P/(n+'.java') for n in ['DhGroundObjectChunk','DhGroundObjectCodec','DhGroundObjectMaterial','DhGroundObjectBiomeTint']]
    sources += [ROOT/P/'client'/(n+'.java') for n in ['DhGroundObjectMaterials','DhGroundObjectFaceMaterial']]
    if args.before_source:
        replaced={'DhGroundObjectChunk.java','DhGroundObjectCodec.java','DhGroundObjectMaterials.java'}
        sources=[args.before_source/p.relative_to(ROOT) if p.name in replaced else p for p in sources]
    fixtures={
      'com/yourname/radaraddon/RadarAddonMod.java':'package com.yourname.radaraddon;public final class RadarAddonMod {public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("tint-check");}',
      'com/yourname/radaraddon/dhground/client/DhGroundObjectCoarseChunk.java':'package com.yourname.radaraddon.dhground.client;final class DhGroundObjectCoarseChunk {boolean compact;DhGroundObjectCoarseColumn[] columns;}',
      'com/yourname/radaraddon/dhground/client/DhGroundObjectCoarseColumn.java':'package com.yourname.radaraddon.dhground.client;final class DhGroundObjectCoarseColumn {String[] materials;}',
    }
    for name,body in fixtures.items():
        path=out/'fixtures'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(body);sources.append(path)
    sources.append(HERE/'TintClientChecks.java')
    stb=[args.stb_dir/name for name in ['lwjgl-stb-3.3.1.jar','lwjgl-stb-3.3.1-natives-linux.jar']]
    if any(not path.exists() for path in stb):raise SystemExit('Official LWJGL STB 3.3.1 API and Linux native jars are required for the actual Minecraft PNG reload listener')
    cp=(args.runtime/'classpath.txt').read_text().strip()+':'+':'.join(str(path.resolve()) for path in stb)
    result=subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-Xlint:-options','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,sources)],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (out/'compile.txt').write_text(result.stdout);print(result.stdout,end='',flush=True)
    if result.returncode:raise SystemExit(result.returncode)
    jar=args.runtime/'client-1.20.1.jar';overlay=out/'colormap-override.zip'
    with zipfile.ZipFile(jar) as vanilla,zipfile.ZipFile(overlay,'w') as pack:
        pack.writestr('pack.mcmeta','{"pack":{"pack_format":15,"description":"Actual vanilla colormaps exchanged to test resource reload"}}')
        pack.writestr('assets/minecraft/textures/colormap/grass.png',vanilla.read('assets/minecraft/textures/colormap/foliage.png'))
        pack.writestr('assets/minecraft/textures/colormap/foliage.png',vanilla.read('assets/minecraft/textures/colormap/grass.png'))
    result=subprocess.run(['java','-ea','-Xmx768m','-XX:ActiveProcessorCount=4','-cp',str(classes)+':'+cp,'com.yourname.radaraddon.dhground.client.TintClientChecks',str(jar),str(overlay),str(exported)],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (out/'checks.txt').write_text('exit_code='+str(result.returncode)+'\n'+result.stdout);print(result.stdout,end='',flush=True)
    raise SystemExit(result.returncode)

if __name__=='__main__':main()
