#!/usr/bin/env python3
"""Actual IFV target and infantry policy checks with real Minecraft geometry/EntityTypeTest.

Reuses the target-policy suite plus the native infantry identity and bounded spatial query
checks. Creative-owner expectations were corrected for the 2026-12-13 targeting bug; see
tools/ai/creative_ground_targets_20261213/README.md for changed requirements. This is not native
Minecraft/VS gameplay, and is not a complete mod build. --baseline-ref substitutes only the
old production GroundIfvTargets, so the same new regression must fail behaviorally.
"""
import argparse
import os
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
spec=importlib.util.spec_from_file_location('prior',ROOT/'tools/ai/ifv8_targets/run.py')
prior=importlib.util.module_from_spec(spec)
spec.loader.exec_module(prior)


def boundary_sources():
    stubs=dict(prior.STUBS)
    world=stubs['net.minecraft.server.level.ServerLevel']
    world=world.replace('new java.util.HashMap<>();','new java.util.LinkedHashMap<>();')
    world=world.replace('public boolean loaded=true;', '''
public long time; public int spatialQueries,maxResultsRequested;
public long getGameTime(){return time;}
public <T extends net.minecraft.world.entity.Entity> void getEntities(
net.minecraft.world.level.entity.EntityTypeTest<net.minecraft.world.entity.Entity,T> type,
net.minecraft.world.phys.AABB box,java.util.function.Predicate<? super T> predicate,
java.util.List<? super T> out,int maximum){
spatialQueries++;maxResultsRequested=Math.max(maxResultsRequested,maximum);
for(net.minecraft.world.entity.Entity entity:entities.values()){
T found=type.tryCast(entity);
if(found!=null&&found.getBoundingBox().intersects(box)&&predicate.test(found)){
out.add(found);if(out.size()>=maximum)return;
}}
}
public boolean loaded=true;''')
    stubs['net.minecraft.server.level.ServerLevel']=world
    stubs['net.minecraft.world.entity.Entity']=stubs['net.minecraft.world.entity.Entity'].replace(
        'public boolean alive=true,removed;', 'public String team=""; public boolean alive=true,removed;')
    stubs['net.minecraft.world.entity.player.Player']=stubs['net.minecraft.world.entity.player.Player'].replace(
        'public String team=""; ', '').replace(
        'return e instanceof Player p&&!team.isEmpty()&&team.equals(p.team);','return e!=null&&!team.isEmpty()&&team.equals(e.team);')
    stubs['com.yourname.radaraddon.campaign.soldier.SoldierMob']='''
public class SoldierMob extends net.minecraft.world.entity.LivingEntity {
public int side=SoldierSide.ENEMY;
public SoldierMob(net.minecraft.server.level.ServerLevel l,java.util.UUID id){super(l,id);}
public int side(){return side;}
}
'''
    stubs['com.yourname.radaraddon.campaign.soldier.FriendlySoldier']='''
public class FriendlySoldier extends SoldierMob {
public java.util.UUID ownerId;
public FriendlySoldier(net.minecraft.server.level.ServerLevel l,java.util.UUID id,java.util.UUID owner){super(l,id);ownerId=owner;side=SoldierSide.FRIENDLY;}
public java.util.UUID owner(){return ownerId;}
}
'''
    return stubs


def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--classpath-file',type=Path)
    ap.add_argument('--jdk',type=Path)
    ap.add_argument('--baseline-ref')
    ap.add_argument('--output',type=Path)
    args=ap.parse_args()
    prior_command=json.loads((ROOT/'tools/ai/ifv8_combat_20261213/evidence/api-command.json').read_text())
    cp=args.classpath_file.read_text().strip() if args.classpath_file else prior_command[prior_command.index('-cp')+1]
    javac=str(args.jdk/'bin/javac') if args.jdk else prior_command[0]
    java=str(Path(javac).with_name('java'))
    native_root=ROOT/'src/main/java/com/yourname/radaraddon/ai/ground/ifv'
    sources=[native_root/(name+'.java') for name in prior.PRODUCTION+('GroundIfvInfantry',)]
    sources.append(ROOT/'src/main/java/com/yourname/radaraddon/campaign/soldier/SoldierSide.java')
    hashes={str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sources}
    evidence={'scope':__doc__.strip(),'baseline_ref':args.baseline_ref,'source_sha256':hashes,'results':[]}
    with tempfile.TemporaryDirectory(prefix='ifv-native-infantry-') as folder:
        work=Path(folder);stubs=work/'stubs';classes=work/'classes';classes.mkdir()
        paths=[]
        for name,body in boundary_sources().items():
            path=stubs/Path(name.replace('.','/')+'.java');path.parent.mkdir(parents=True,exist_ok=True)
            path.write_text('package '+name.rpartition('.')[0]+';\n'+body);paths.append(path)
        old_check=work/'TargetPolicyCheck.java';old_check.write_text(prior.HARNESS)
        if args.baseline_ref:
            old=work/'baseline/com/yourname/radaraddon/ai/ground/ifv/GroundIfvTargets.java';old.parent.mkdir(parents=True)
            result=subprocess.run(['git','show',args.baseline_ref+':src/main/java/com/yourname/radaraddon/ai/ground/ifv/GroundIfvTargets.java'],cwd=ROOT,capture_output=True,text=True,check=True)
            old.write_text(result.stdout);sources=[old if p.name=='GroundIfvTargets.java' else p for p in sources]
            hashes[str((native_root/'GroundIfvTargets.java').relative_to(ROOT))]=hashlib.sha256(old.read_bytes()).hexdigest()
        command=[javac,'-proc:none','--release','17','-encoding','UTF-8','-cp',cp,'-sourcepath',str(stubs),'-d',str(classes)]
        result=subprocess.run(command+[str(p) for p in paths+sources+[old_check,HERE/'InfantryChecks.java']],capture_output=True,text=True)
        evidence['compile']={'exit':result.returncode,'output':result.stdout+result.stderr}
        if result.returncode:
            print(result.stdout+result.stderr)
        else:
            for cls in ('TargetPolicyCheck','InfantryChecks'):
                result=subprocess.run([java,'-ea','-cp',str(classes)+os.pathsep+cp,cls],capture_output=True,text=True)
                evidence['results'].append({'suite':cls,'exit':result.returncode,'output':result.stdout+result.stderr})
                print(cls+': '+(result.stdout+result.stderr).strip())
    output=args.output or HERE/'evidence'/('baseline.json' if args.baseline_ref else 'result.json')
    output.parent.mkdir(parents=True,exist_ok=True);output.write_text(json.dumps(evidence,ensure_ascii=False,indent=2)+'\n')
    if evidence['compile']['exit'] or any(r['exit'] for r in evidence['results']):
        raise SystemExit(1)


if __name__=='__main__':
    main()
