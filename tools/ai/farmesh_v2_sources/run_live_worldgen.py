#!/usr/bin/env python3
"""Start actual vanilla 1.20.1 DedicatedServer with production FarMesh data producer/capture.
Test-only instrumentation adds an end-tick callback and skips spawn prewarming. Minecraft chunk/worldgen/light classes are untouched.
Forge events, VS exclusion, configuration and player-subscription validation are explicit fixtures; not Forge/pack visual acceptance.
"""
import argparse
import importlib.util
from pathlib import Path
import subprocess
import shutil
import zipfile

ROOT = Path(__file__).resolve().parents[3]
HERE = Path(__file__).resolve().parent
P = 'com/yourname/radaraddon/'

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--runtime',type=Path,required=True)
    parser.add_argument('--output',type=Path,required=True)
    parser.add_argument('--dump-only',action='store_true')
    parser.add_argument('--existing-world',type=Path)
    parser.add_argument('--automatic',action='store_true')
    parser.add_argument('--edit-check',action='store_true')
    args=parser.parse_args();output=args.output.resolve();classes=output/'classes';serverdir=output/'server'
    if classes.exists():shutil.rmtree(classes)
    classes.mkdir(parents=True);serverdir.mkdir(parents=True,exist_ok=True)
    if args.existing_world and not (serverdir/'world').exists():shutil.copytree(args.existing_world,serverdir/'world')
    spec=importlib.util.spec_from_file_location('old',ROOT/'tools/ai/farmesh_objects_server/run_server_checks.py')
    old=importlib.util.module_from_spec(spec);spec.loader.exec_module(old);fixtures=dict(old.FIXTURES)
    fixtures[P+'dhground/DhGroundObjectServer.java']='''package com.yourname.radaraddon.dhground;
public final class DhGroundObjectServer {
static boolean wanted(DhGroundObjectWorld w,int x,int z){return ObjectLiveWorldgenProbe.wanted && w.level.getServer().isSameThread() && z==-128 && (x==128||x==256);}
public static void demand(net.minecraft.server.level.ServerPlayer p,boolean enabled,int r,long token){throw new AssertionError("No network in live fixture");}}
'''
    fixtures[P+'vs2/VS2ReflectionHelper.java']='''package com.yourname.radaraddon.vs2;
public final class VS2ReflectionHelper {
public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level level){return level instanceof net.minecraft.server.level.ServerLevel;}
public static boolean isShipyardClaimChunk(net.minecraft.world.level.Level level,int x,int z){return false;}}
'''
    fixtures[P+'dhground/DhGroundConfig.java']='''package com.yourname.radaraddon.dhground;
public final class DhGroundConfig {
public static boolean server(){return true;} public static boolean meshObjects(){return true;} public static int meshObjectsRadius(){return 2048;}
public static boolean meshObjectsGenerate(){return true;} public static int meshObjectsGenerationConcurrency(){return 1;}
public static double meshObjectsGenerationMaxMspt(){return 35;} public static boolean meshObjectsDhImport(){return false;}}
'''
    sources=[p for p in (ROOT/'src/main/java'/P/'dhground').glob('DhGroundObject*.java') if p.name!='DhGroundObjectServer.java']
    sources += [ROOT/'src/main/java'/P/'dhground'/(n+'.java') for n in ('DhGroundNetwork','DhGroundChannelVersion')]
    sources+=list((HERE/'live').glob('*.java'))
    for name,contents in fixtures.items():
        f=output/'compile-fixtures'/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(contents);sources.append(f)
    cp=(args.runtime/'classpath.txt').read_text().strip()
    export='java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED'
    cmd=['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','--add-exports',export,
         '-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,sources)]
    compile=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,cwd=output)
    (output/'compile.log').write_text(compile.stdout);print(compile.stdout,flush=True)
    if compile.returncode:raise SystemExit(compile.returncode)
    agent=output/'worldgen-test-agent.jar'
    with zipfile.ZipFile(agent,'w') as jar:
        jar.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nPremain-Class: farmesh.verification.ObjectWorldgenAgent\n\n')
        for f in (classes/'farmesh/verification').glob('ObjectWorldgenAgent*.class'):jar.write(f,str(f.relative_to(classes)))
    (serverdir/'eula.txt').write_text('eula=true\n')
    (serverdir/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nenforce-secure-profile=false\nlevel-seed=848291\nlevel-type=minecraft:normal\nspawn-protection=0\nview-distance=2\nsimulation-distance=2\nsync-chunk-writes=false\nmax-tick-time=-1\n')
    resultFile=serverdir/'live-worldgen-result.txt'
    if resultFile.exists():resultFile.unlink()
    cmd=['java','-Dfarmesh.dumpOnly='+str(args.dump_only).lower(),'-Dfarmesh.existingDisk='+str(bool(args.existing_world)).lower(),'-Dfarmesh.automatic='+str(args.automatic).lower(),'-Dfarmesh.editCheck='+str(args.edit_check).lower(),'-Xmx1536m','-XX:ActiveProcessorCount=4','--add-exports',export,'-javaagent:'+str(agent),'-cp',str(classes)+':'+cp,
         'net.minecraft.server.Main','--nogui','--safeMode']
    with (output/'server.log').open('w') as log:
        process=subprocess.Popen(cmd,cwd=serverdir,text=True,stdout=log,stderr=subprocess.STDOUT)
        try:code=process.wait(timeout=240)
        except subprocess.TimeoutExpired:
            process.kill();process.wait();print('LIVE_WORLDGEN_TIMEOUT; see '+str(output/'server.log'),flush=True);raise SystemExit(2)
    print((output/'server.log').read_text()[-18000:],flush=True)
    if not resultFile.exists() or not resultFile.read_text().startswith('LIVE_WORLDGEN_PASS'):
        raise SystemExit(code or 1)
    print(resultFile.read_text(),flush=True)

if __name__=='__main__':main()
