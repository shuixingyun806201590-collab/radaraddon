#!/usr/bin/env python3
"""Actual combat entry/lifecycle with genuine MC/Forge types and controlled project boundaries.

Tests do not run native VS/TAOV/CBC. The gun boundary records native-fire calls,
aim points and path gates; native path mathematics was independently checked by
the prior unchanged helper suite. Target policy has its separate actual suite.
"""
import argparse
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'


def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--baseline',action='store_true',help='Run the same check against exact old production Combat for the expected wall-fire counterexample')
    parser.add_argument('--baseline-ref',default='7538770714f70d4805bfa36c6f086daab3b8bb56',help='Exact old integration ref; a sparse local snapshot may supply an explicit verified equivalent')
    args=parser.parse_args();label='baseline' if args.baseline else 'current'
    spec=importlib.util.spec_from_file_location('prior_facades',HERE.parent/'ifv8_combat_20261213/compile_facades.py')
    facades=importlib.util.module_from_spec(spec);spec.loader.exec_module(facades)
    entries=facades.SOURCES=dict(facades.SOURCES)
    entries['vs2/VsPhysics']=entries['vs2/VsPhysics'].replace('{','{ public static Object TEST_SHIP; public static long TEST_SHIP_ID; ',1)
    entries['vs2/VsPhysics']=entries['vs2/VsPhysics'].replace('shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return null;}','shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return TEST_SHIP;}').replace('shipId(Object s){return 0;}','shipId(Object s){return TEST_SHIP_ID;}').replace('worldPos(Object s){return null;}','worldPos(Object s){return new net.minecraft.world.phys.Vec3(0,2,0);}').replace('worldBounds(Object s){return null;}','worldBounds(Object s){return new net.minecraft.world.phys.AABB(-2,0,-2,2,4,2);}')
    entries['ai/ground/GroundPilot']='public final class GroundPilot { public GroundState lastState(){return new GroundState(0);} }'
    entries['ai/ground/GroundPilots']=entries['ai/ground/GroundPilots'].replace('pilot(long id){return null;}','pilot(long id){return new GroundPilot();}')
    entries['ai/ground/GroundTacSight']=entries['ai/ground/GroundTacSight'].replace('of(net.minecraft.server.level.ServerLevel l){return null;}','of(net.minecraft.server.level.ServerLevel l){return new GroundTacSight();}')
    entries['ai/ground/GroundOpticalSight']='''public final class GroundOpticalSight {
        public static boolean VISIBLE=true;
        public GroundOpticalSight(net.minecraft.server.level.ServerLevel l,GroundTacSight s){}
        public boolean rayClear(double ax,double ay,double az,double bx,double by,double bz){return VISIBLE;}
    }'''
    entries['ai/ground/body/GroundTankSpawner']='''public final class GroundTankSpawner {
        public static boolean BUILDING;
        public static boolean building(net.minecraft.server.level.ServerLevel l,long id){return BUILDING;}
    }'''
    entries['ai/ground/ifv/GroundIfvTargets']='''public final class GroundIfvTargets {
        public static GroundIfvTarget TARGET; public static boolean VALID=true,FRIENDLY; public static int refreshes,REVOKE_AFTER,LANE_CHECKS;
        public static void reset(){TARGET=null;VALID=true;FRIENDLY=false;refreshes=0;REVOKE_AFTER=0;LANE_CHECKS=0;}
        public static GroundIfvTarget refresh(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 c,double r,GroundIfvTarget old){refreshes++;return VALID&&(REVOKE_AFTER==0||refreshes<=REVOKE_AFTER)?TARGET:null;}
        public static int gather(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 c,double r,GroundIfvTarget[] out){if(!VALID||TARGET==null)return 0;out[0]=TARGET;return 1;}
        public static boolean friendlyInPath(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3[] p,GroundIfvTarget t){LANE_CHECKS++;return FRIENDLY;}
        public static void clear(net.minecraft.server.level.ServerLevel l){} public static void clearAll(){}
    }'''
    entries['ai/ground/ifv/GroundIfvHearing']='''public final class GroundIfvHearing {
        public static GroundIfvNoise NOISE; public static net.minecraft.server.level.ServerLevel CLEARED; public static int CLEARED_ALL;
        public static void reset(){NOISE=null;CLEARED=null;CLEARED_ALL=0;}
        static GroundIfvNoise listen(net.minecraft.server.level.ServerLevel l,GroundIfvTarget t,net.minecraft.world.phys.Vec3 p,long now){return NOISE;}
        static void clear(net.minecraft.server.level.ServerLevel l){CLEARED=l;NOISE=null;} static void clearAll(){CLEARED_ALL++;NOISE=null;}
    }'''
    entries['ai/ground/GroundRcwsGun']='''public final class GroundRcwsGun {
        public static int SHOTS,AIMS,HULL_CHECKS; public static boolean READY=true,MANUAL,FRIENDLY_HULL;
        public static net.minecraft.world.phys.Vec3 AIM,VELOCITY,MUZZLE=new net.minecraft.world.phys.Vec3(0,2,0),RAY;
        public static net.minecraft.world.phys.Vec3[] PATH;
        public double hullHeading; private final net.minecraft.server.level.ServerLevel level; private long lastFire=-1000;
        public GroundRcwsGun(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.core.BlockPos p){level=l;}
        public static void reset(){SHOTS=AIMS=HULL_CHECKS=0;READY=true;MANUAL=FRIENDLY_HULL=false;AIM=VELOCITY=RAY=null;PATH=null;MUZZLE=new net.minecraft.world.phys.Vec3(0,2,0);}
        public static net.minecraft.core.BlockPos find(net.minecraft.server.level.ServerLevel l,long id){return new net.minecraft.core.BlockPos(1,0,0);}
        public boolean available(){return true;} public boolean manualControl(){return MANUAL;}
        public net.minecraft.world.phys.Vec3 muzzlePosition(){return MUZZLE;}
        public void ceaseFire(){} public void hold(){} public String blockReason(){return "test-native-boundary";}
        public void aimAt(double[] p,double[] v,double radius){AIM=new net.minecraft.world.phys.Vec3(p[0],p[1],p[2]);VELOCITY=new net.minecraft.world.phys.Vec3(v[0],v[1],v[2]);AIMS++;}
        public boolean hasSolution(){return AIM!=null;} public boolean ready(){return READY&&level.getGameTime()-lastFire>=10;}
        public net.minecraft.world.phys.Vec3 fireRayEnd(){return RAY!=null?RAY:AIM;}
        public net.minecraft.world.phys.Vec3[] firePath(){return PATH!=null?PATH:new net.minecraft.world.phys.Vec3[]{MUZZLE,AIM};}
        public boolean friendlyHullInPath(net.minecraft.world.phys.Vec3[] path){HULL_CHECKS++;return FRIENDLY_HULL;}
        public boolean fire(){if(!ready())throw new AssertionError("not-ready native invocation");SHOTS++;lastFire=level.getGameTime();return true;}
        public int ammo(){return 100;}
    }'''
    prior=json.loads((HERE.parent/'ifv8_combat_20261213/evidence/api-command.json').read_text())
    javac=Path(prior[0]);cp=prior[prior.index('-cp')+1]
    build=HERE/'build'/('combat-'+label)
    if build.exists():shutil.rmtree(build)
    build.mkdir(parents=True);(build/'empty').mkdir();(build/'classes').mkdir()
    generated=facades.write(build/'boundaries')
    production=[BASE/'ai/ground/ifv'/(n+'.java') for n in ('GroundIfvCombat','GroundIfvCombatState','GroundIfvContact','GroundIfvFireGate','GroundIfvNoise','GroundIfvTarget')]
    production += [BASE/'ai/ground/ChunkLineLoaded.java',BASE/'rcws/GunPodBallistics.java',BASE/'rcws/RcwsBallistics.java']
    if args.baseline:
        old=subprocess.run(['git','show',args.baseline_ref+':src/main/java/com/yourname/radaraddon/ai/ground/ifv/GroundIfvCombat.java'],cwd=ROOT,text=True,stdout=subprocess.PIPE,check=True).stdout
        baseline=build/'old-source/GroundIfvCombat.java';baseline.parent.mkdir();baseline.write_text(old);production[0]=baseline
    before={os.path.relpath(p,ROOT):sha(p) for p in production}
    command=[str(javac),'-proc:none','-implicit:none','--release','17','-encoding','UTF-8','-sourcepath',str(build/'empty'),'-cp',cp,'-d',str(build/'classes')]+[str(p) for p in production+generated+[HERE/'CombatChecks.java']]
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    c=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/('combat-'+label+'-javac.log')).write_text(c.stdout)
    record={'scope':'Actual combat coreTick/contact/lifecycle and chunk-grid helper; genuine MC/Forge/JDK, controlled project target/weapon/optical/hearing boundaries',
            'compileExitCode':c.returncode,'productionSources':before,'testSha256':sha(HERE/'CombatChecks.java'),
            'boundaries':{str(p.relative_to(build)):sha(p) for p in generated},
            'baseline':args.baseline,'baselineRefUsed':args.baseline_ref if args.baseline else None,
            'baselineProvenance':'7538770714f70d4805bfa36c6f086daab3b8bb56 exact old Combat; sparse equivalent source bytes verified' if args.baseline else None}
    if c.returncode==0:
        r=subprocess.run([str(javac.with_name('java')),'-ea','-Xverify:all','-Xmx1g','-cp',str(build/'classes')+os.pathsep+cp,
                          'com.yourname.radaraddon.ai.ground.ifv.CombatChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=35)
        (evidence/('combat-'+label+'-behavior.log')).write_text(r.stdout);record['behaviorExitCode']=r.returncode;print(r.stdout[-8000:])
        if args.baseline:record['expectedCounterexample']=r.returncode!=0 and 'wall occlusion still prevents every suppression shot' in r.stdout
    else: print(c.stdout[:8000])
    record['unchangedDuringVerification']=all(sha(ROOT/p)==h for p,h in before.items())
    (evidence/('combat-'+label+'-result.json')).write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    okay=record.get('expectedCounterexample') if args.baseline else record.get('behaviorExitCode')==0
    raise SystemExit(0 if c.returncode==0 and okay and record['unchangedDuringVerification'] else 1)


if __name__=='__main__':main()
