#!/usr/bin/env python3
"""Incremental failed-build regression. No existing gate/path/policy suite reruns.

Actual Combat/Spawner methods run with real MC/Forge types. The generated core
shape retains the source's exact NBT, latch, tick and removal methods and fields;
only onLoad/onChunkUnloaded are omitted because vanilla Mojmap has no Forge super
hooks. That boundary is recorded, not claimed as full Core Forge compilation.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import compile_facades

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()

def without_hook(source,name):
    mark='public void '+name+'()'
    at=source.index(mark)
    start=source.rfind('@Override',0,at)
    if start<0:raise ValueError('hook shape changed')
    begin=source.index('{',at);depth=1;end=begin+1
    while depth:
        if source[end]=='{':depth+=1
        elif source[end]=='}':depth-=1
        end+=1
    removed=source[start:end]
    return source[:start]+source[end:],hashlib.sha256(removed.encode()).hexdigest()

def main():
    p=argparse.ArgumentParser()
    p.add_argument('--minecraft-runtime',type=Path,required=True)
    p.add_argument('--forge-runtime',type=Path,required=True)
    a=p.parse_args();rt=a.minecraft_runtime.resolve();forge=a.forge_runtime.resolve()
    jdk=Path((rt/'jdk-home.txt').read_text().strip())
    jars=[Path(x) for x in (rt/'classpath.txt').read_text().strip().split(os.pathsep)]
    jars+=sorted(forge.glob('*.jar'))+sorted((forge/'dependencies').glob('*.jar'))
    if not all(x.is_file() for x in jars):raise SystemExit('missing genuine dependency jar')
    cp=os.pathsep.join(str(x) for x in jars)
    build=HERE/'build/build-failure'
    if build.exists():shutil.rmtree(build)
    build.mkdir(parents=True)
    entries=compile_facades.SOURCES
    del entries['ai/ground/core/GroundCoreBlockEntity']
    entries['vs2/VsPhysics']=entries['vs2/VsPhysics'].replace('{','{ public static Object TEST_SHIP; public static long TEST_SHIP_ID; ',1)
    entries['vs2/VsPhysics']=entries['vs2/VsPhysics'].replace('shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return null;}','shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return TEST_SHIP;}').replace('shipId(Object s){return 0;}','shipId(Object s){return TEST_SHIP_ID;}')
    entries['ai/ground/GroundPilots']=entries['ai/ground/GroundPilots'].replace('{','{ public static int TEST_TICKS; ',1)
    entries['ai/ground/GroundPilots']=entries['ai/ground/GroundPilots'].replace('coreTick(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.core.Direction d,String model){}','coreTick(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.core.Direction d,String model){TEST_TICKS++;}')
    facades=compile_facades.write(build/'facades')
    original=BASE/'ai/ground/core/GroundCoreBlockEntity.java'
    shape=original.read_text();omitted={}
    for name in ('onLoad','onChunkUnloaded'):shape,omitted[name]=without_hook(shape,name)
    generated=build/'core-shape/com/yourname/radaraddon/ai/ground/core/GroundCoreBlockEntity.java'
    generated.parent.mkdir(parents=True);generated.write_text(shape)
    sources=sorted((BASE/'ai/ground/ifv').glob('*.java'))+[BASE/x for x in ('ai/ground/GroundRcwsGun.java','ai/ground/tac/GroundGunPort.java','ai/ground/body/GroundTankSpawner.java','rcws/GunPodBallistics.java','rcws/RcwsBallistics.java')]
    before={str(x.relative_to(ROOT)):sha(x) for x in sources+[original]}
    classes=build/'classes';classes.mkdir();empty=build/'empty';empty.mkdir()
    cmd=[str(jdk/'bin/javac'),'-proc:none','-implicit:none','--release','17','-encoding','UTF-8','-sourcepath',str(empty),'-cp',cp,'-d',str(classes)]+[str(x) for x in sources+facades+[generated,HERE/'BuildFailureChecks.java']]
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    c=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'build-failure-javac.log').write_text(c.stdout)
    result={'scope':'Actual failed-build combat/spawner lifecycle with controlled project boundaries; core source shape excludes only unavailable Forge super hooks','compileExitCode':c.returncode,'productionSources':before,'coreShapeSha256':sha(generated),'omittedCoreMethodsSha256':omitted,'facades':{str(x.relative_to(build)):sha(x) for x in facades},'dependencies':[{'path':str(x),'sha256':sha(x)} for x in jars]}
    if c.returncode==0:
        r=subprocess.run([str(jdk/'bin/java'),'-ea','-Xverify:all','-Xmx1g','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.ai.ground.ifv.BuildFailureChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=35)
        (evidence/'build-failure-behavior.log').write_text(r.stdout)
        result['behaviorExitCode']=r.returncode
    result['unchangedDuringVerification']=all(sha(ROOT/n)==h for n,h in before.items())
    (evidence/'build-failure-result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps({k:v for k,v in result.items() if k not in ('productionSources','facades','dependencies')},ensure_ascii=False,indent=2))
    if c.returncode: print(c.stdout[:6000])
    elif result.get('behaviorExitCode'): print((evidence/'build-failure-behavior.log').read_text()[-6000:])
    raise SystemExit(0 if c.returncode==0 and result.get('behaviorExitCode')==0 and result['unchangedDuringVerification'] else 1)

if __name__=='__main__':main()
