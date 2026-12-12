#!/usr/bin/env python3
"""Execute unmodified GroundRcwsGun helpers against real MC math/Level types.

Only project/native-world lookups are controlled. No native VS/TAOV/CBC or Forge
server is running. Fixtures represent one loaded station and one ship velocity.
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

def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()

def main():
    p=argparse.ArgumentParser()
    p.add_argument('--minecraft-runtime',type=Path,required=True)
    p.add_argument('--forge-runtime',type=Path,required=True)
    a=p.parse_args();rt=a.minecraft_runtime.resolve();forge=a.forge_runtime.resolve()
    jdk=Path((rt/'jdk-home.txt').read_text().strip())
    cp=(rt/'classpath.txt').read_text().strip()+os.pathsep+os.pathsep.join(str(x) for x in sorted(forge.glob('*.jar')))
    build=HERE/'build/path-check'
    if build.exists():shutil.rmtree(build)
    build.mkdir(parents=True)
    entries=compile_facades.SOURCES
    def add_field(name,decl):
        entries[name]=entries[name].replace('{','{ '+decl+' ',1)
    add_field('vs2/VsPhysics','public static Object TEST_SHIP;')
    entries['vs2/VsPhysics']=entries['vs2/VsPhysics'].replace('shipById(net.minecraft.world.level.Level l,long id){return null;}','shipById(net.minecraft.world.level.Level l,long id){return TEST_SHIP;}')
    add_field('vs2/VS2ReflectionHelper','public static net.minecraft.server.level.ServerLevel TEST_YARD;')
    entries['vs2/VS2ReflectionHelper']=entries['vs2/VS2ReflectionHelper'].replace('resolveShipyardLevel(Object s,net.minecraft.world.level.Level l){return null;}','resolveShipyardLevel(Object s,net.minecraft.world.level.Level l){return TEST_YARD;}')
    add_field('rcws/GunPodCbc','public static net.minecraft.world.phys.Vec3 TEST_VELOCITY;')
    entries['rcws/GunPodCbc']=entries['rcws/GunPodCbc'].replace('shipVelPerTick(Object s,net.minecraft.world.phys.Vec3 p){return null;}','shipVelPerTick(Object s,net.minecraft.world.phys.Vec3 p){return TEST_VELOCITY;}')
    add_field('rcws/RcwsStationBlockEntity','public static net.minecraft.world.phys.Vec3 TEST_MUZZLE, TEST_LOOK;')
    entries['rcws/RcwsStationBlockEntity']=entries['rcws/RcwsStationBlockEntity'].replace('worldMuzzle(){return null;}','worldMuzzle(){return TEST_MUZZLE;}').replace('worldLook(){return null;}','worldLook(){return TEST_LOOK;}')
    facades=compile_facades.write(build/'facades')
    base=ROOT/'src/main/java/com/yourname/radaraddon'
    sources=[base/x for x in ('ai/ground/GroundRcwsGun.java','ai/ground/tac/GroundGunPort.java','rcws/GunPodBallistics.java','rcws/RcwsBallistics.java')]
    before={str(x.relative_to(ROOT)):sha(x) for x in sources}
    classes=build/'classes';classes.mkdir()
    empty=build/'empty';empty.mkdir()
    command=[str(jdk/'bin/javac'),'-proc:none','-implicit:none','--release','17','-encoding','UTF-8','-sourcepath',str(empty),'-cp',cp,'-d',str(classes)]+[str(x) for x in sources+facades+[HERE/'RcwsPathChecks.java']]
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    r=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'path-javac.log').write_text(r.stdout)
    result={'scope':'Real production RCWS helper and ballistics execution, real MC types, controlled project boundaries; no native world or weapon spawn','compileExitCode':r.returncode,'productionSources':before,'facades':{str(x.relative_to(build)):sha(x) for x in facades}}
    if r.returncode==0:
        run=[str(jdk/'bin/java'),'-ea','-Xverify:all','-Xmx1g','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.ai.ground.RcwsPathChecks']
        t=subprocess.run(run,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=35)
        (evidence/'path-behavior.log').write_text(t.stdout)
        result['behaviorExitCode']=t.returncode
    result['unchangedDuringVerification']=all(sha(ROOT/x)==h for x,h in before.items())
    (evidence/'path-result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps({k:v for k,v in result.items() if k not in ('productionSources','facades')},ensure_ascii=False,indent=2))
    if r.returncode: print(r.stdout[:5000])
    elif result.get('behaviorExitCode'): print((evidence/'path-behavior.log').read_text()[-5000:])
    raise SystemExit(0 if r.returncode==0 and result.get('behaviorExitCode')==0 and result['unchangedDuringVerification'] else 1)

if __name__=='__main__':main()
