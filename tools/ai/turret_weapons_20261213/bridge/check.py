#!/usr/bin/env python3
"""Run complete production bridge ownership and pose logic under declared engine boundaries."""
from pathlib import Path
import argparse,hashlib,json,os,runpy,subprocess,shutil
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
SOURCE=ROOT/'src/main/java/com/yourname/radaraddon/contraption/weapon'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def method(source,signature):
 start=source.index(signature);a=source.index('{',start);i=a+1;depth=1
 while depth:
  if source[i]=='{':depth+=1
  elif source[i]=='}':depth-=1
  i+=1
 return source[start:i]
def reference(name):
 d=json.loads((HERE/'reference'/name).read_text())
 c=d['content'];actual=hashlib.sha1(('blob '+str(len(c.encode()))+'\0').encode()+c.encode()).hexdigest()
 if d.get('sha') and d['sha']!=actual:raise RuntimeError('Git blob mismatch '+name)
 return d
def main():
 ap=argparse.ArgumentParser();ap.add_argument('--runtime',type=Path,required=True);args=ap.parse_args()
 runtime=args.runtime;jdk=Path((runtime/'jdk-home.txt').read_text().strip());cp=(runtime/'classpath.txt').read_text().strip()
 build=HERE/'build';evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
 if build.exists():shutil.rmtree(build)
 fixtures=build/'fixtures';classes=build/'classes';classes.mkdir(parents=True)
 fixtures.mkdir(parents=True)
 data=runpy.run_path(str(HERE/'facades.py'))['FACADES']
 data=runpy.run_path(str(HERE/'helpers.py'),init_globals={'FACADES':data})['FACADES']
 ace=reference('ace.json');vec=reference('vec-helper.json');mat=reference('matrices.json')
 # These are exact Create 0.5.1.j methods, not a reimplementation of its transform arithmetic.
 forward=method(ace['content'],'public Vec3 toGlobalVector(Vec3 localVec, float partialTicks, boolean prevAnchor)')
 inverse=method(ace['content'],'public Vec3 toLocalVector(Vec3 globalVec, float partialTicks, boolean prevAnchor)')
 rotate=method(vec['content'],'public static Vec3 rotate(Vec3 vec, double deg, Axis axis)')
 center=method(vec['content'],'public static Vec3 getCenterOf(Vec3i pos)')
 data['com/simibubi/create/foundation/utility/VecHelper']='''import net.minecraft.world.phys.Vec3;import net.minecraft.core.*;import net.minecraft.core.Direction.Axis;import net.minecraft.util.Mth;
 public class VecHelper {public static final Vec3 CENTER_OF_ORIGIN=new Vec3(.5,.5,.5);'''+rotate+'\n'+center+'}'
 data['com/simibubi/create/content/contraptions/AbstractContraptionEntity']='''import net.minecraft.world.phys.Vec3;import net.minecraft.core.BlockPos;import com.simibubi.create.foundation.utility.VecHelper;
 public class AbstractContraptionEntity extends net.minecraft.world.entity.Entity {
 public final Contraption c;public int statePackets;public float yawOffset;public net.minecraft.world.phys.AABB lastBounds;
 public AbstractContraptionEntity(net.minecraft.world.level.Level l,int id,Contraption value){world=l;this.id=id;c=value;}
 public Contraption getContraption(){return c;}public Vec3 getAnchorVec(){return position();}public Vec3 getPrevAnchorVec(){return position();}
 public Vec3 applyRotation(Vec3 p,float t){return p;}public Vec3 reverseRotation(Vec3 p,float t){return p;}
 public Vec3 toGlobalVector(Vec3 p,float t){return toGlobalVector(p,t,false);}
 public Vec3 toLocalVector(Vec3 p,float t){return toLocalVector(p,t,false);}
 public float getYawOffset(){return yawOffset;}public void setBoundingBox(net.minecraft.world.phys.AABB box){lastBounds=box;}
 public void setBlock(BlockPos p,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo i){c.blocks.put(p,i);statePackets++;}
 public static class ContraptionRotationState{public float xRotation,yRotation,zRotation;}
 '''+forward+'\n'+inverse+'}'
 data['com/verr1/taov/blocks/cannon_companion/CannonCompanionContraptionEntity']='''import com.simibubi.create.content.contraptions.*;import net.minecraft.core.*;import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.contraption.weapon.TaovCompanionPose;
 public class CannonCompanionContraptionEntity extends AbstractContraptionEntity {
 protected BlockPos controllerPos;protected Direction angleDirection=Direction.UP,leftDirection=Direction.NORTH;
 protected boolean multiTurret;protected float yawOffset;protected double angle,prevAngle;
 public CannonCompanionContraptionEntity(net.minecraft.world.level.Level l,int id,Contraption c){super(l,id,c);}
 public void controller(BlockPos p){controllerPos=p;}public float getAngle(float t){return (float)(prevAngle+(angle-prevAngle)*t);}
 public void configure(Direction axis,Direction left,boolean multi,double value,float offset){angleDirection=axis;leftDirection=left;multiTurret=multi;angle=prevAngle=value;yawOffset=offset;}
 public Vec3 getAnchorVec(){try{return super.getAnchorVec().add(TaovCompanionPose.offset(this));}catch(Exception ex){throw new RuntimeException(ex);}}
 public Vec3 getPrevAnchorVec(){try{return super.getPrevAnchorVec().add(TaovCompanionPose.offset(this));}catch(Exception ex){throw new RuntimeException(ex);}}
 public Vec3 applyRotation(Vec3 p,float t){try{return TaovCompanionPose.rotate(this,p,t,false);}catch(Exception ex){throw new RuntimeException(ex);}}
 public Vec3 reverseRotation(Vec3 p,float t){try{return TaovCompanionPose.rotate(this,p,t,true);}catch(Exception ex){throw new RuntimeException(ex);}}
 }'''
 generated=[]
 for name,body in data.items():
  p=fixtures/(name+'.java');p.parent.mkdir(parents=True,exist_ok=True)
  p.write_text('package '+name.rsplit('/',1)[0].replace('/','.')+';\n'+body+'\n');generated.append(p)
 names=['ContraptionWeapons','WeaponMount','WeaponAddress','WeaponDevice','WeaponBinding','WeaponCell','WeaponLayout','WeaponStorage','TaovCompanionPose','TaovCompanionFields','TaovCompanionFieldCache']
 production=[SOURCE/(n+'.java') for n in names];before={str(p.relative_to(ROOT)):sha(p) for p in production}
 cmd=[str(jdk/'bin/javac'),'--release','17','-proc:none','-implicit:none','-encoding','UTF-8','-sourcepath',str(build/'empty'),'-cp',cp,'-d',str(classes)]+list(map(str,production+generated+[HERE/'BridgeChecks.java']))
 (evidence/'compile-command.json').write_text(json.dumps(cmd,indent=2)+'\n')
 compile=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
 (evidence/'javac.log').write_text(compile.stdout)
 if compile.returncode:print(compile.stdout);raise SystemExit(compile.returncode)
 run=subprocess.run([str(jdk/'bin/java'),'-ea','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.contraption.weapon.BridgeChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
 (evidence/'behavior.log').write_text(run.stdout)
 # Execute the actual interaction sight body with native Minecraft shape and traversal algorithms.
 sight_data=runpy.run_path(str(HERE/'sight_facades.py'))['extend'](data)
 sight_sources=[]
 sight_root=build/'sight-fixtures'
 for name,body in sight_data.items():
  p=sight_root/(name+'.java');p.parent.mkdir(parents=True,exist_ok=True)
  p.write_text('package '+name.rsplit('/',1)[0].replace('/','.')+';\n'+body+'\n');sight_sources.append(p)
 sight_classes=build/'sight-classes';sight_classes.mkdir()
 sight_prod=production+[SOURCE/'WeaponSight.java',ROOT/'src/main/java/com/yourname/radaraddon/ai/ground/ChunkLineLoaded.java']
 for p in sight_prod:before[str(p.relative_to(ROOT))]=sha(p)
 sight_cmd=[str(jdk/'bin/javac'),'--release','17','-proc:none','-implicit:none','-encoding','UTF-8','-sourcepath',str(build/'empty'),'-cp',cp,'-d',str(sight_classes)]+list(map(str,sight_prod+sight_sources+[HERE/'SightChecks.java']))
 sight_compile=subprocess.run(sight_cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
 (evidence/'sight-javac.log').write_text(sight_compile.stdout)
 if sight_compile.returncode:print(sight_compile.stdout);raise SystemExit(sight_compile.returncode)
 sight=subprocess.run([str(jdk/'bin/java'),'-ea','-cp',str(sight_classes)+os.pathsep+cp,'com.yourname.radaraddon.contraption.weapon.SightChecks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
 (evidence/'sight.log').write_text(sight.stdout)
 translation=method(mat['content'],'public static void translateToEntity(Matrix4f matrix, Entity entity, float partialTicks)')
 assert all(part in translation for part in ('entity.getX()','entity.getY()','entity.getZ()'))
 assert 'getAnchorVec' not in mat['content'] and 'entity.applyLocalTransforms(model, partialTicks)' in mat['content']
 unchanged=all(sha(ROOT/p)==digest for p,digest in before.items())
 result={'compileExitCode':compile.returncode,'runtimeExitCode':run.returncode,'sightCompileExitCode':sight_compile.returncode,'sightRuntimeExitCode':sight.returncode,'productionSources':before,'unchangedDuringRun':unchanged,
 'engineBoundary':'World, BE, storage containers and outbound network are explicit deterministic facades; no real modded server or Mixin application claimed.',
 'realMathAndNbt':'MC 1.20.1 Vec3/BlockPos/Direction/CompoundTag, JOML 1.10.5; exact Create 0.5.1.j VecHelper.rotate and ACE forward/inverse method bodies.',
 'sourceProof':'Actual ContraptionMatrices uses raw entity xyz and native applyLocalTransforms, so the corrected getAnchorVec does not add left twice to rendering.',
 'references':[{k:d[k] for k in ('repository','ref','path','sha')} for d in (ace,vec,mat)],'behaviorLogSha256':sha(evidence/'behavior.log')}
 (evidence/'result.json').write_text(json.dumps(result,indent=2)+'\n')
 print(run.stdout);print(sight.stdout);print(json.dumps({k:result[k] for k in ('compileExitCode','runtimeExitCode','sightRuntimeExitCode','unchangedDuringRun')}))
 raise SystemExit(0 if run.returncode==0 and sight.returncode==0 and unchanged else 1)
if __name__=='__main__':main()

