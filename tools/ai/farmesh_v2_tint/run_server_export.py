#!/usr/bin/env python3
"""Export actual dedicated-server capture with its real biome definitions; color tables deliberately remain untouched."""
import argparse, importlib.util, shutil, subprocess, zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[3]
HERE=Path(__file__).resolve().parent
P='com/yourname/radaraddon/'

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--runtime',required=True,type=Path)
    parser.add_argument('--output',required=True,type=Path)
    parser.add_argument('--existing-world',required=True,type=Path)
    parser.add_argument('--before-source',type=Path)
    args=parser.parse_args();out=args.output.resolve();classes=out/'classes';server=out/'server'
    classes.mkdir(parents=True,exist_ok=True);server.mkdir(exist_ok=True)
    if not (server/'world').exists():shutil.copytree(args.existing_world,server/'world')
    spec=importlib.util.spec_from_file_location('boundaries',ROOT/'tools/ai/farmesh_objects_server/run_server_checks.py')
    boundaries=importlib.util.module_from_spec(spec);spec.loader.exec_module(boundaries);fixtures=dict(boundaries.FIXTURES)
    fixtures[P+'dhground/DhGroundObjectServer.java']='''package com.yourname.radaraddon.dhground;
public final class DhGroundObjectServer {static boolean wanted(DhGroundObjectWorld w,int x,int z){return ObjectLiveWorldgenProbe.wanted&&w.level.getServer().isSameThread()&&x==128&&z==-128;}
public static void demand(net.minecraft.server.level.ServerPlayer p,boolean e,int r,long t){throw new AssertionError("network fixture");}}'''
    fixtures[P+'dhground/DhGroundConfig.java']='''package com.yourname.radaraddon.dhground;
public final class DhGroundConfig {public static boolean server(){return true;}public static boolean meshObjects(){return true;}
public static int meshObjectsRadius(){return 2048;}public static boolean meshObjectsGenerate(){return true;}
public static int meshObjectsGenerationConcurrency(){return 1;}public static double meshObjectsGenerationMaxMspt(){return 35;}public static boolean meshObjectsDhImport(){return false;}}'''
    fixtures[P+'vs2/VS2ReflectionHelper.java']='''package com.yourname.radaraddon.vs2;
public final class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level l){return l instanceof net.minecraft.server.level.ServerLevel;}
public static boolean isShipyardClaimChunk(net.minecraft.world.level.Level l,int x,int z){return false;}}'''
    sources=[p for p in (ROOT/'src/main/java'/P/'dhground').glob('DhGroundObject*.java') if p.name!='DhGroundObjectServer.java']
    sources += [ROOT/'src/main/java'/P/'dhground'/(n+'.java') for n in ['DhGroundNetwork','DhGroundChannelVersion']]
    if args.before_source:
        replaced={'DhGroundObjectCapture.java','DhGroundObjectSnapshot.java','DhGroundObjectChunk.java','DhGroundObjectCodec.java','DhGroundObjectDhAccess.java'}
        sources=[args.before_source/p.relative_to(ROOT) if p.name in replaced else p for p in sources]
    sources += [HERE/'live/ObjectLiveWorldgenProbe.java',ROOT/'tools/ai/farmesh_v2_sources/live/ObjectWorldgenAgent.java']
    for name,contents in fixtures.items():
        path=out/'fixtures'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(contents);sources.append(path)
    cp=(args.runtime/'classpath.txt').read_text().strip();export='java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED'
    compile=subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','--add-exports',export,'-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,sources)],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (out/'compile.txt').write_text(compile.stdout);print(compile.stdout,end='',flush=True)
    if compile.returncode:raise SystemExit(compile.returncode)
    agent=out/'tint-agent.jar'
    with zipfile.ZipFile(agent,'w') as jar:
        jar.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nPremain-Class: farmesh.verification.ObjectWorldgenAgent\n\n')
        for path in (classes/'farmesh/verification').glob('ObjectWorldgenAgent*.class'):jar.write(path,str(path.relative_to(classes)))
    (server/'eula.txt').write_text('eula=true\n')
    (server/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nenforce-secure-profile=false\nlevel-seed=848291\nview-distance=2\nsimulation-distance=2\nsync-chunk-writes=false\nmax-tick-time=-1\n')
    result=server/'tint-server-result.txt'
    if result.exists():result.unlink()
    with (out/'server.txt').open('w') as log:
        process=subprocess.Popen(['java','-Xmx1536m','-XX:ActiveProcessorCount=4','--add-exports',export,'-javaagent:'+str(agent),'-cp',str(classes)+':'+cp,'net.minecraft.server.Main','--nogui','--safeMode'],cwd=server,stdout=log,stderr=subprocess.STDOUT)
        try:code=process.wait(timeout=150)
        except subprocess.TimeoutExpired:process.kill();process.wait();raise SystemExit('Tint dedicated server timed out')
    print('\n'.join(line for line in (out/'server.txt').read_text().splitlines() if 'TINT_' in line or 'Exception' in line or 'Error' in line or 'All dimensions' in line),flush=True)
    if code or not result.exists():raise SystemExit(code or 1)
    print(result.read_text(),end='')

if __name__=='__main__':main()
