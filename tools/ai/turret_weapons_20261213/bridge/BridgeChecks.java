package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.*;
import com.verr1.taov.blocks.cannon_companion.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import org.joml.*;

public final class BridgeChecks {
 static int assertions,scenarios,geometry,oldGeometryFailures;
 static final SimDevice DEVICE=new SimDevice();
 static final SimBlock GUN=new SimBlock("gun"),LEGACY=new SimBlock("legacy"),BATTERY=new SimBlock("battery");
 static void check(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
 static void near(Vec3 a,Vec3 b,double epsilon,String message){check(a.distanceToSqr(b)<=epsilon*epsilon,message+": "+a+" / "+b);}
 static CompoundTag tag(int value){CompoundTag t=new CompoundTag();t.putString("id","test");t.putInt("value",value);t.putInt("x",999);return t;}
 static AbstractContraptionEntity entity(Level level,int id,BlockPos anchor,BlockPos local,BlockState state,CompoundTag tag){
  Contraption c=new Contraption();c.anchor=anchor;c.blocks.put(local,new StructureBlockInfo(local,state,tag));
  AbstractContraptionEntity e=new AbstractContraptionEntity(level,id,c);e.position=Vec3.atLowerCornerOf(anchor);level.entities.put(id,e);return e;
 }
 static void reset(){ContraptionWeapons.clear();WeaponNetwork.sent.clear();DEVICE.ticks=0;DEVICE.clicks=0;}
 public static void main(String[] args)throws Exception {
  ContraptionWeapons.register(DEVICE);
  ownership();scope();inventory();persistence();client();aliases();poseServer();geometry();
  System.out.println("PASS bridge scenarios="+scenarios+" assertions="+assertions+" geometryCases="+geometry+" originalFrameFailures="+oldGeometryFailures);
 }
 static void ownership(){
  reset();Level l=new Level();BlockPos local=new BlockPos(2,3,4);int before=BlockEntity.restores;
  AbstractContraptionEntity a=entity(l,11,new BlockPos(100,64,20),local,GUN.defaultBlockState(),tag(41));
  ContraptionWeapons.admit(a);WeaponMount one=ContraptionWeapons.at(a,local);
  check(one!=null&&one.blockEntity().value==41,"restore captured NBT");
  check(one.local().equals(local)&&one.original().equals(new BlockPos(102,67,24)),"local versus original");
  for(int i=0;i<20;i++)check(ContraptionWeapons.at(a,local).blockEntity()==one.blockEntity(),"one live BE");
  check(BlockEntity.restores==before+1,"restore once");
  check(one.blockEntity().getBlockPos().equals(local),"NBT x does not become absolute BE position");
  check(ContraptionWeapons.byBE(one.blockEntity()).entity()==a,"renderer identity binding");
  ContraptionWeapons.tick(a);ContraptionWeapons.tick(a);check(DEVICE.ticks==1,"one tick per game time");
  l.time++;ContraptionWeapons.tick(a);check(DEVICE.ticks==2,"next tick advances");
  WeaponAddress good=one.address();check(ContraptionWeapons.resolve(l,good)!=null,"exact address");
  check(ContraptionWeapons.resolve(l,new WeaponAddress(good.entityId(),UUID.randomUUID(),local))==null,"reject recycled entity ID");
  check(ContraptionWeapons.resolve(new Level(),good)==null,"reject other world");
  Level fake=new Level();fake.fake=true;check(ContraptionWeapons.all(fake).isEmpty(),"fake world not scanned");
  check(ContraptionWeapons.all(l).size()==1,"only indexed carrier");
  ContraptionWeapons.forget(a);check(ContraptionWeapons.byBE(one.blockEntity())==null,"forget binding");
  check(a.getContraption().presentBlockEntities.get(local)==one.blockEntity(),"forget never deletes native BE");
  scenarios++;
 }
 static void scope(){
  reset();Level l=new Level();BlockPos local=new BlockPos(1,0,0);
  var a=entity(l,21,new BlockPos(100,50,0),local,GUN.defaultBlockState(),tag(1));
  var b=entity(l,22,new BlockPos(200,60,0),local,GUN.defaultBlockState(),tag(2));
  WeaponMount ma=ContraptionWeapons.at(a,local),mb=ContraptionWeapons.at(b,local);
  ContraptionWeapons.run(ma,()->{
   check(ContraptionWeapons.blockEntity(l,ma.original())==ma.blockEntity(),"scope A reads its BE");
   check(ContraptionWeapons.blockEntity(l,mb.original())==null,"scope never falls through to other carrier");
   ContraptionWeapons.run(mb,()->check(ContraptionWeapons.current(l).entity()==b,"nested scope B"));
   check(ContraptionWeapons.current(l).entity()==a,"restore outer scope");
   check(ContraptionWeapons.setState(l,ma.original(),ma.state().withVariant(7),3),"structure state change");
  });
  check(ContraptionWeapons.current(l)==null,"scope cleared");
  check(ma.state().variant()==7&&ma.blockEntity().getBlockState().variant()==7,"BE and snapshot state together");
  check(l.worldWrites==0&&l.worldReads==0,"scope never queries local world coordinates");
  try{ContraptionWeapons.run(ma,()->{throw new IllegalArgumentException("expected");});}catch(IllegalArgumentException expected){}
  check(ContraptionWeapons.current(l)==null,"exception clears scope");
  var twin=entity(l,23,a.getContraption().anchor,local,GUN.defaultBlockState(),tag(3));ContraptionWeapons.admit(twin);
  check(ContraptionWeapons.byOriginal(l,ma.original())==null,"ambiguous old anchor rejected");
  ContraptionWeapons.unload(l);check(ContraptionWeapons.all(l).isEmpty(),"unload clears level index");
  scenarios++;
 }
 static void inventory(){
  reset();Level l=new Level();BlockPos p=BlockPos.ZERO;
  var a=entity(l,31,new BlockPos(1,60,1),p,GUN.defaultBlockState(),tag(7));
  SimInventory authoritative=new SimInventory(83,14);
  a.getContraption().testStorage().testEntries().put(p,new MountedStorage(authoritative));
  WeaponMount m=ContraptionWeapons.at(a,p);SimBe gun=(SimBe)m.blockEntity();
  check(gun.getItem(0).count==83&&gun.getItem(1).count==14,"mounted storage wins over stale captured inventory");
  check(a.getContraption().testStorage().testEntries().isEmpty(),"one inventory owner");
  check(a.getContraption().testStorage().rebuilds==1,"shared handler rebuilt once");
  ContraptionWeapons.at(a,p);check(a.getContraption().testStorage().rebuilds==1,"no second transfer");
  var failure=entity(l,32,new BlockPos(5,60,1),p,GUN.defaultBlockState(),tag(9));
  SimBe target=new SimBe(p,GUN.defaultBlockState());target.items[0]=new ItemStack(5);target.items[1]=new ItemStack(6);target.fail=true;
  failure.getContraption().presentBlockEntities.put(p,target);
  failure.getContraption().testStorage().testEntries().put(p,new MountedStorage(new SimInventory(91,92)));
  check(ContraptionWeapons.at(failure,p)==null,"failed transfer blocks operation");
  check(target.items[0].count==5&&target.items[1].count==6,"failed transfer rolled back target");
  check(failure.getContraption().testStorage().testEntries().containsKey(p),"failed transfer retains source");
  ContraptionWeapons.flush(failure,true);check(failure.getContraption().blocks.get(p).nbt().getInt("value")==9,"failed transfer not persisted");
  target.fail=false;check(ContraptionWeapons.at(failure,p)!=null,"explicit successful retry");
  check(target.items[0].count==91&&target.items[1].count==92,"retry copies source once");
  var bad=entity(l,33,new BlockPos(9,60,1),p,GUN.defaultBlockState(),tag(1));
  bad.getContraption().testStorage().testEntries().put(p,new MountedStorage(new SimInventory(3)));
  check(ContraptionWeapons.at(bad,p)==null,"slot mismatch never truncates or invents ammunition");
  check(!bad.getContraption().testStorage().testEntries().isEmpty(),"slot mismatch preserves authoritative storage");
  var clamped=entity(l,34,new BlockPos(10,60,1),p,GUN.defaultBlockState(),tag(1));
  SimBe limiter=new SimBe(p,GUN.defaultBlockState());limiter.clamp=true;
  clamped.getContraption().presentBlockEntities.put(p,limiter);
  clamped.getContraption().testStorage().testEntries().put(p,new MountedStorage(new SimInventory(7,8)));
  check(ContraptionWeapons.at(clamped,p)==null,"silent slot clamping rejects transfer");
  check(limiter.getItem(0).count==0&&clamped.getContraption().testStorage().testEntries().get(p).getItemHandler().getStackInSlot(0).getCount()==7,"clamping rollback preserves ammunition");
  scenarios++;
 }
 static void persistence(){
  reset();Level l=new Level();BlockPos p=BlockPos.ZERO;
  var a=entity(l,41,new BlockPos(10,64,10),p,GUN.defaultBlockState(),tag(12));
  a.getContraption().blocks.put(p.above(),new StructureBlockInfo(p.above(),BATTERY.defaultBlockState(),tag(4000)));
  WeaponMount m=ContraptionWeapons.at(a,p);
  ContraptionWeapons.run(m,()->{
   var all=ContraptionWeapons.members(l,BlockEntity.class);check(all.size()==2,"same structure real NBT members");
   BlockEntity battery=ContraptionWeapons.blockEntity(l,m.original().above());battery.value-=1000;
   check(ContraptionWeapons.changed(battery),"battery dirty stays in structure");
  });
  ContraptionWeapons.tick(a);
  check(a.getContraption().blocks.get(p.above()).nbt().getInt("value")==3000,"FE mutation survives snapshot save");
  check(a.getContraption().presentBlockEntities.get(p.above()).ticks==0,"arbitrary member never ticks");
  m.blockEntity().value=19;ContraptionWeapons.changed(m.blockEntity());ContraptionWeapons.flush(a,true);
  check(a.getContraption().blocks.get(p).nbt().getInt("value")==19,"complete inventory/state save");
  check(WeaponNetwork.sent.get(WeaponNetwork.sent.size()-1).tag().getInt("value")==19,"complete client snapshot");
  var missing=entity(l,42,new BlockPos(20,64,20),p,GUN.defaultBlockState(),null);
  check(ContraptionWeapons.at(missing,p)==null,"missing normal NBT not fabricated");
  var legacy=entity(l,43,new BlockPos(30,64,30),p,LEGACY.defaultBlockState(),null);
  check(ContraptionWeapons.at(legacy,p).blockEntity().value==0,"explicit legacy upgrade is empty");
  scenarios++;
 }
 static void client(){
  reset();Level l=new Level();l.isClientSide=true;BlockPos p=BlockPos.ZERO;
  var e=entity(l,51,new BlockPos(10,60,0),p,GUN.defaultBlockState(),tag(1));ContraptionWeapons.admit(e);
  WeaponMount m=ContraptionWeapons.at(e,p);BlockEntity old=m.blockEntity();
  Level virtual=new Level();virtual.fake=true;old.setLevel(virtual);
  check(ContraptionWeapons.byBE(old).level()==l,"render virtual world never changes owner");
  ContraptionWeapons.changed(old);ContraptionWeapons.flush(e,true);check(WeaponNetwork.sent.isEmpty(),"client never publishes state");
  ContraptionWeapons.apply(l,new WeaponSnapshot(m.address(),m.state(),tag(77)));
  check(ContraptionWeapons.at(e,p).blockEntity()==old&&old.value==77,"client updates same live BE");
  check(e.getContraption().specialRenderedBlockEntities.size()==1,"renderer gets exactly one instance");
  ContraptionWeapons.apply(l,new WeaponSnapshot(new WeaponAddress(e.id,UUID.randomUUID(),p),m.state(),tag(99)));
  check(old.value==77,"wrong UUID cannot replace client contents");
  scenarios++;
 }
 static void aliases(){
  reset();Level l=new Level();BlockPos back=BlockPos.ZERO,front=back.relative(Direction.EAST);
  var e=entity(l,61,new BlockPos(10,60,0),back,GUN.defaultBlockState(),tag(1));
  e.getContraption().blocks.put(front,new StructureBlockInfo(front,GUN.defaultBlockState().asFront(),null));
  check(ContraptionWeapons.at(e,front)==null,"front never invents BE");
  WeaponMount root=ContraptionWeapons.interactionAt(e,front);check(root!=null&&root.local().equals(back),"front exact same-structure root");
  ContraptionWeapons.run(root,()->ContraptionWeapons.setState(l,root.original().relative(Direction.EAST),GUN.defaultBlockState().asFront().withVariant(9),3));
  check(e.statePackets==1,"front uses native state-only synchronization");
  check(e.getContraption().blocks.get(front).nbt()==null,"front remains no inventory");
  ServerPlayer player=new ServerPlayer(l);
  WeaponAddress clicked=new WeaponAddress(e.id,e.uuid,front);
  ContraptionWeapons.click(player,new WeaponClick(clicked,InteractionHand.MAIN_HAND,Direction.NORTH,Vec3.atCenterOf(front)));
  check(DEVICE.clicks==1&&DEVICE.lastRoot.equals(back),"front click runs real back once");
  ContraptionWeapons.click(player,new WeaponClick(clicked,InteractionHand.MAIN_HAND,Direction.NORTH,Vec3.atCenterOf(front)));
  check(DEVICE.clicks==1,"same tick duplicate rejected");
  l.time++;WeaponSight.visible=false;
  ContraptionWeapons.click(player,new WeaponClick(clicked,InteractionHand.MAIN_HAND,Direction.NORTH,Vec3.atCenterOf(front)));
  check(DEVICE.clicks==1,"failed sight blocks operation");
  WeaponSight.visible=true;l.time++;
  check(!ContraptionWeapons.interact(e,player,back,InteractionHand.MAIN_HAND,Direction.NORTH),"ID-only native server call never executes weapon");
  scenarios++;
 }
 static void poseServer()throws Exception{
  reset();Level l=new Level();Contraption c=new Contraption();c.anchor=new BlockPos(1,60,1);
  CannonCompanionContraptionEntity e=new CannonCompanionContraptionEntity(l,71,c);
  BlockPos control=new BlockPos(0,60,0);e.controller(control);
  CannonCompanionBlockEntity be=new CannonCompanionBlockEntity(control,BATTERY.defaultBlockState());be.attached=e;
  l.bes.put(control,be);SimCannonMount mount=new SimCannonMount(control.relative(be.left),BATTERY.defaultBlockState());
  AbstractContraptionEntity cannon=new AbstractContraptionEntity(l,72,new Contraption());cannon.yawOffset=90;
  mount.cannon=cannon;mount.yaw=37;l.bes.put(mount.getBlockPos(),mount);
  check(TaovCompanionPose.prepare(e),"server real controller/mount link");
  check(be.angle==-37&&e.getAngle(1)==-37,"server follows CBC yaw");
  check(TaovCompanionPose.rotation(e).yRotation==53,"server includes CBC yaw offset");
  be.attached=null;check(!TaovCompanionPose.prepare(e),"detached controller rejected");
  be.attached=e;l.loaded=false;check(!TaovCompanionPose.prepare(e),"unloaded controller never forced");
  l.loaded=true;mount.yaw=Float.NaN;check(!TaovCompanionPose.prepare(e),"invalid numeric pose rejected");
  scenarios++;
 }
 static void geometry()throws Exception{
  reset();Level l=new Level();l.isClientSide=true;Vec3 raw=new Vec3(1_000_000,70,12);
  double[] angles={-180,-45,0,37,180};float[] offsets={-90,0,90};double[] scales={.5,1,3};
  for(Direction axis:Direction.values())for(Direction left:Direction.values())for(boolean multi:new boolean[]{false,true})
  for(double angle:angles)for(float offset:offsets)for(double scale:scales){
   var shipMatrix=new Matrix4d().translate(1000,25,-400).rotateXYZ(.3,-.7,.2).scale(scale).translate(-1_000_000,-70,-12);
   SimShip ship=new SimShip(99,shipMatrix);l.ship=ship;
   Contraption c=new Contraption();c.anchor=BlockPos.containing(raw);BlockPos local=new BlockPos(2,-1,4);
   c.blocks.put(local,new StructureBlockInfo(local,GUN.defaultBlockState(),tag(3)));
   CannonCompanionContraptionEntity e=new CannonCompanionContraptionEntity(l,100,c);e.position=raw;e.configure(axis,left,multi,angle,offset);
   WeaponMount m=ContraptionWeapons.at(e,local);
   Vec3 sample=new Vec3(2.75,-.2,4.33);
   Matrix4d nativeRender=new Matrix4d().translate(raw.x,raw.y,raw.z);
   if(!multi)nativeRender.translate(left.getStepX(),left.getStepY(),left.getStepZ());
   nativeRender.translate(.5,.5,.5).rotate(java.lang.Math.toRadians(angle+offset),
      axis.getAxis()==Direction.Axis.X?1:0,axis.getAxis()==Direction.Axis.Y?1:0,axis.getAxis()==Direction.Axis.Z?1:0).translate(-.5,-.5,-.5);
   Vector3d expected=new Matrix4d(shipMatrix).mul(nativeRender).transformPosition(new Vector3d(sample.x,sample.y,sample.z));
   Vec3 world=m.localPoint(sample);
   near(world,new Vec3(expected.x,expected.y,expected.z),.004,"native rendered frame equals emitted/clicked point");
   near(m.worldToBuilt(world),sample.add(Vec3.atLowerCornerOf(c.anchor)),.001,"inverse frame");
   Vec3 builtDirection=new Vec3(.25,.4,1);near(m.directionToBuilt(m.direction(builtDirection)),builtDirection,.001,"direction inverse");
   BlockPos original=BlockPos.containing(raw.add(.5,.5,.5));if(!multi)original=original.relative(left);
   check(TaovCompanionPose.disassembly(e).offset().equals(original),"disassembly left exactly once");
   var rotation=TaovCompanionPose.rotation(e);
   float actual=axis.getAxis()==Direction.Axis.X?rotation.xRotation:axis.getAxis()==Direction.Axis.Y?rotation.yRotation:rotation.zRotation;
   check(actual==(float)angle+offset,"collision rotation equals render");
   Vec3 old=com.simibubi.create.foundation.utility.VecHelper.rotate(sample.subtract(.5,.5,.5),angle,axis.getAxis()).add(.5,.5,.5).add(raw);
   Vector3d oldWorld=shipMatrix.transformPosition(new Vector3d(old.x,old.y,old.z));
   if(new Vec3(oldWorld.x,oldWorld.y,oldWorld.z).distanceToSqr(new Vec3(expected.x,expected.y,expected.z))>.01)oldGeometryFailures++;
   geometry++;
  }
  check(oldGeometryFailures>2000,"original TAOV frame reproduces bug");
  scenarios++;
 }
}

