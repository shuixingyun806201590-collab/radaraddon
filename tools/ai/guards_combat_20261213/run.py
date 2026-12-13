#!/usr/bin/env python3
"""Runs complete modified auxiliary production classes with explicit engine/native-shot boundaries."""
import argparse, hashlib, importlib.util, json, os, shutil, subprocess
from pathlib import Path
HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
OLD = ROOT / 'tools/ai/turret_weapons_20261213/secondary'
SRC = ROOT / 'src/main/java'
ap=argparse.ArgumentParser()
ap.add_argument('--jdk',type=Path,default=Path(os.environ.get('TURRET_JAVA_HOME','/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2')))
args=ap.parse_args()
build=HERE/'build/aux';code=build/'src';classes=build/'classes';evidence=HERE/'evidence'
if build.exists():shutil.rmtree(build)
code.mkdir(parents=True);classes.mkdir();evidence.mkdir(exist_ok=True)
spec=importlib.util.spec_from_file_location('reference_facades', OLD/'behavior_facades.py')
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);facades=dict(m.FACADES)
tag='net/minecraft/nbt/CompoundTag.java'
facades[tag]=facades[tag][:-1]+'public int getInt(String k){return (int)getLong(k);}public void putInt(String k,int v){putLong(k,v);}}'
facades['com/yourname/radaraddon/bread/hardkill/BreadApsBlockEntity.java']='''package com.yourname.radaraddon.bread.hardkill;
public class BreadApsBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
public int ammo=4;public boolean sealed;public BreadApsBlockEntity(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){super(l,p,"radaraddon:aps_type_1_green");}
public void sealMagazine(){sealed=true;ammo=Math.min(4,ammo);}public void capSealedRounds(int n){ammo=Math.min(ammo,Math.max(0,n));}public int rounds(){return ammo;}}
'''
facades['com/yourname/radaraddon/ai/ground/ifv/GroundIfvTarget.java']='''package com.yourname.radaraddon.ai.ground.ifv;
public record GroundIfvTarget(long shipId, net.minecraft.world.phys.Vec3 position, net.minecraft.world.phys.Vec3 velocity) {}'''
facades['com/yourname/radaraddon/ai/ground/ifv/GroundIfvTargets.java']='''package com.yourname.radaraddon.ai.ground.ifv;
public class GroundIfvTargets {public static boolean friendly,valid=true;
public static GroundIfvTarget refresh(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 c,double r,GroundIfvTarget t){return valid?t:null;}
public static boolean friendlyInPath(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3[] p,GroundIfvTarget t){return friendly;}}
'''
facades['com/yourname/radaraddon/campaign/CampaignGuardAps.java']='''package com.yourname.radaraddon.campaign;
public class CampaignGuardAps {public static void reconcile(net.minecraft.server.level.ServerLevel l,long id){}}
'''
prefix='com/yourname/radaraddon/'
files=[prefix+'ai/ground/secondary/'+n+'.java' for n in ['GroundSecondaryBallistics','GroundSecondarySolution','GroundSecondaryRules','GroundSecondaryRef','GroundSecondaryMounts','GroundSecondaryLine','GroundSecondaryGuns','GroundSecondaryWeapons','GroundSecondaryReload','GroundGuardDevices']]
files += [prefix+p+'.java' for p in ['ai/ground/guards/GroundGuardRules','ai/ground/tac/GroundTrack','ai/ground/tac/GroundTacRules','ai/ground/ChunkLineLoaded','bread/block/BreadHmgRules','rcws/GunPodBallistics','rcws/RcwsBallistics']]
hashes={}
for rel in files:
    raw=(SRC/rel).read_bytes();p=code/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(raw);hashes[rel]=hashlib.sha256(raw).hexdigest()
for rel,source in facades.items():
    p=code/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source)
shutil.copy2(OLD/'SecondaryBehaviorChecks.java',code/'SecondaryBehaviorChecks.java')
shutil.copy2(HERE/'GuardAuxChecks.java',code/'GuardAuxChecks.java')
cmd=[str(args.jdk/'bin/javac'),'--release','17','-encoding','UTF-8','-d',str(classes),*map(str,sorted(code.rglob('*.java')))]
r=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(evidence/'aux-javac.log').write_text(r.stdout)
if r.returncode: print(r.stdout);raise SystemExit(r.returncode)
reports=[]
for harness in ['SecondaryBehaviorChecks','GuardAuxChecks']:
    r=subprocess.run([str(args.jdk/'bin/java'),'-ea','-cp',str(classes),prefix.replace('/','.')+'ai.ground.secondary.'+harness],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/(harness+'.log')).write_text(r.stdout);print(r.stdout.strip());reports.append({'name':harness,'exit':r.returncode,'output':r.stdout})
    if r.returncode:raise SystemExit(r.returncode)
report={'production_classes':len(files),'boundary':'Complete production Java; explicit engine/native projectile and policy feed facades. Not a game or Gradle run.','sources':hashes,'facades':sorted(facades),'runs':reports}
(evidence/'aux-result.json').write_text(json.dumps(report,indent=2)+'\n')
