#!/usr/bin/env python3
"""Execute the exact SiegeInfantry.spawn method against explicit insertion boundaries.

No production source rewrite: the method text, access modifier and body are copied
verbatim. The containing class provides only its surrounding fields and unrelated
query signatures. This is a logic test, not native MC/CBC runtime validation.
"""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import os
import shutil
import subprocess
import sys

HERE=Path(__file__).resolve().parent
TASK=HERE.parent
ROOT=TASK.parents[2]
BASE=ROOT/'src/main/java/com/yourname/radaraddon'
DECLARATION='private static boolean spawn(ServerLevel l, CampaignSiegeInfantryOrder o, int kind, int squad, int i, int n, BlockPos at)'

def load_module(name,path):
    spec=importlib.util.spec_from_file_location(name,path)
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module);return module

def exact_method(source):
    start=source.index(DECLARATION)
    begin=source.index('{',start);end=begin+1;depth=1
    while depth:
        if source[end]=='{':depth+=1
        elif source[end]=='}':depth-=1
        end+=1
    return source[start:end]

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--jdk',type=Path,default=Path(os.environ['JAVA_HOME']) if os.environ.get('JAVA_HOME') else None)
    args=parser.parse_args()
    javac=args.jdk/'bin/javac' if args.jdk else shutil.which('javac')
    java=args.jdk/'bin/java' if args.jdk else shutil.which('java')
    if not javac or not java:raise SystemExit('JDK 17 required: set JAVA_HOME or pass --jdk PATH')
    behavior=load_module('motor_behavior_script',TASK/'test_behavior.py')
    facades=load_module('motor_spawn_facades',HERE/'facades.py');facades.SOURCES=dict(facades.SOURCES)
    source_path=BASE/'campaign/soldier/SiegeInfantry.java';raw=source_path.read_bytes();source=raw.decode();method=exact_method(source)
    # Only surrounding state and imported dependencies are modeled. The copied method is unmodified.
    key='com/yourname/radaraddon/campaign/soldier/SiegeInfantry'
    body=facades.SOURCES[key]
    imports='import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import net.minecraft.util.Mth;import com.yourname.radaraddon.campaign.CampaignSiegeInfantryOrder;\n'
    facades.SOURCES[key]=imports+body[:-1]+'\nprivate static final java.util.Map<Integer,SoldierSquad> SQUADS=squads;\n'+method+'\n}'
    facades.SOURCES['com/yourname/radaraddon/campaign/soldier/SiegeSoldier']='''public class SiegeSoldier extends net.minecraft.world.entity.Entity implements SoldierBody {
        public int town,squad,member,role;public double goalX,goalZ;public float yBodyRot,yHeadRot;public boolean hasGoal,wanted=true;public String name="";
        public SiegeSoldier(net.minecraft.server.level.ServerLevel l,int t,int s){super(l);town=t;squad=s;}
        public int town(){return town;}public int squad(){return squad;}public long stamp(){return -870000L-town;}
        public void moveTo(double x,double y,double z,float yaw,float pitch){setPos(x,y,z);}
        public void setKind(int k){role=k;}public int roleId(){return role;}
        public void setCustomName(net.minecraft.network.chat.Component c){name=c.text();}
    }'''
    facades.SOURCES['com/yourname/radaraddon/campaign/soldier/SoldierContent']='public final class SoldierContent {public static net.minecraft.world.entity.EntityType<SiegeSoldier> SOLDIER;}'
    facades.SOURCES['com/yourname/radaraddon/campaign/soldier/SoldierSquads']='public final class SoldierSquads {public static double[] offset(int i,int n){return new double[]{i*0.5,0};}}'
    facades.SOURCES['com/yourname/radaraddon/campaign/soldier/SoldierWorld']='public final class SoldierWorld {public SoldierWorld(net.minecraft.server.level.ServerLevel l){}public boolean standable(int x,int y,int z){return true;}}'
    facades.SOURCES['com/yourname/radaraddon/campaign/soldier/SoldierGround']='public interface SoldierGround {boolean standable(int x,int y,int z);}'
    facades.SOURCES['com/yourname/radaraddon/campaign/soldier/SoldierPose']='public final class SoldierPose {public static final int WALK=1,AIM=2,RELOAD=3,SIGNAL=4,CROUCH=5,RUSH=6,PRONE=7,THROW=8,DRAG=9,DOWNED=10;}'
    facades.SOURCES['com/yourname/radaraddon/campaign/CampaignSiegeInfantryOrder']='''public final class CampaignSiegeInfantryOrder {
        public final int town,kind,count,sector;public final double x,z;public final long at;
        public CampaignSiegeInfantryOrder(int town,int kind,int count,int sector,double x,double z,long at){this.town=town;this.kind=kind;this.count=count;this.sector=sector;this.x=x;this.z=z;this.at=at;}
    }'''
    facades.SOURCES['net/minecraft/util/Mth']=facades.SOURCES['net/minecraft/util/Mth'][:-1]+'public static final float RAD_TO_DEG=(float)(180/Math.PI);public static double atan2(double y,double x){return Math.atan2(y,x);}}'
    build=HERE/'build-spawn';evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    if build.exists():shutil.rmtree(build)
    build.mkdir();classes=build/'classes';classes.mkdir()
    boundary=facades.write(build/'facades');production=[]
    before={str(source_path.relative_to(ROOT)):hashlib.sha256(raw).hexdigest()}
    sources=behavior.SOURCES+['campaign/soldier/MotorSquad.java','campaign/soldier/SoldierKind.java']
    for relative in sources:
        src=BASE/relative;contents=src.read_bytes();before[str(src.relative_to(ROOT))]=hashlib.sha256(contents).hexdigest()
        dst=build/'production'/relative;dst.parent.mkdir(parents=True,exist_ok=True);dst.write_bytes(contents);production.append(dst)
    command=[str(javac),'--release','17','-encoding','UTF-8','-d',str(classes),*[str(p) for p in production+boundary+[HERE/'SpawnChecks.java']]]
    compiled=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(evidence/'spawn-javac.log').write_text(compiled.stdout)
    if compiled.returncode:print(compiled.stdout);return 1
    result=subprocess.run([str(java),'-cp',str(classes),'com.yourname.radaraddon.campaign.soldier.SpawnChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (evidence/'spawn.log').write_text(result.stdout);print(result.stdout,end='')
    unchanged=all(hashlib.sha256((ROOT/p).read_bytes()).hexdigest()==h for p,h in before.items())
    record={'scope':'Exact production SiegeInfantry.spawn method dynamic execution; 14 complete production classes with explicit engine/project boundaries; not native gameplay',
            'compileExit':compiled.returncode,'behaviorExit':result.returncode,'productionUnchangedDuringRun':unchanged,
            'productionSources':before,'method':{'source':str(source_path.relative_to(ROOT)),'declaration':DECLARATION,'sha256':hashlib.sha256(method.encode()).hexdigest(),'bytes':len(method.encode()),'rewritten':False},
            'surroundingClassBoundary':'SiegeInfantry SQUADS and unrelated query methods provided by tests/facades.py; only exact private spawn method is production',
            'facadeDefinitionsSha256':hashlib.sha256((HERE/'facades.py').read_bytes()).hexdigest(),'spawnDriverSha256':hashlib.sha256((HERE/'test_spawn.py').read_bytes()).hexdigest(),
            'nativeGame':'NOT_RUN'}
    (evidence/'spawn-result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n')
    return 0 if result.returncode==0 and unchanged else 1

if __name__=='__main__':sys.exit(main())
