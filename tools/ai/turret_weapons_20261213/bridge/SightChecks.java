package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.*;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Matrix4d;

public final class SightChecks {
 static int count;
 static void check(boolean value,String message){count++;if(!value)throw new AssertionError(message);}
 static net.minecraft.nbt.CompoundTag tag(){var t=new net.minecraft.nbt.CompoundTag();t.putString("id","gun");t.putInt("value",1);return t;}
 static AbstractContraptionEntity entity(Level level,int id,BlockPos anchor,net.minecraft.world.level.block.state.BlockState state){
  Contraption c=new Contraption();c.anchor=anchor;c.blocks.put(BlockPos.ZERO,new StructureBlockInfo(BlockPos.ZERO,state,tag()));
  AbstractContraptionEntity e=new AbstractContraptionEntity(level,id,c);e.position=Vec3.atLowerCornerOf(anchor);level.entities.put(id,e);return e;
 }
 public static void main(String[] args){
  ContraptionWeapons.register(new SimDevice());ServerLevel level=new ServerLevel();
  SimBlock gun=new SimBlock("gun");gun.shape=Shapes.box(.2,0,.2,.8,1.4,.8);
  var entity=entity(level,200,new BlockPos(10,64,0),gun.defaultBlockState());
  WeaponMount mount=ContraptionWeapons.at(entity,BlockPos.ZERO);
  ServerPlayer player=new ServerPlayer(level);player.eye=new Vec3(10.5,64.8,-2);
  Vec3 hit=new Vec3(.5,.8,.2);
  check(WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"ordinary visible valid surface");
  check(!WeaponSight.clear(mount,player,BlockPos.ZERO,new Vec3(Double.NaN,0,0)),"NaN rejected");
  check(!WeaponSight.clear(mount,player,BlockPos.ZERO,new Vec3(2,.8,.2)),"outside outline rejected");
  gun.shape=Shapes.or(Shapes.box(.1,0,.2,.2,1,.8),Shapes.box(.8,0,.2,.9,1,.8));
  check(!WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"empty hole inside bounds rejected by real closestPointTo");
  gun.shape=Shapes.box(.2,0,.2,.8,1.4,.8);
  player.eye=new Vec3(10.5,64.8,-8);check(!WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"true world reach rejected");
  player.eye=new Vec3(10.5,64.8,-2);player.spectator=true;check(!WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"spectator rejected");
  player.spectator=false;player.world=new ServerLevel();check(!WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"other level rejected");
  player.world=level;
  Block wall=new Block("wall");BlockPos obstruction=new BlockPos(0,0,-1);
  entity.c.blocks.put(obstruction,new StructureBlockInfo(obstruction,wall.defaultBlockState(),null));
  check(!WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"same contraption solid obstruction");
  entity.c.blocks.remove(obstruction);wall.shape=Shapes.box(-1,0,0,0,1,1);
  BlockPos neighbour=new BlockPos(1,0,-1);entity.c.blocks.put(neighbour,new StructureBlockInfo(neighbour,wall.defaultBlockState(),null));
  check(!WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"overhanging neighbouring outline obstruction");
  entity.c.blocks.remove(neighbour);
  level.loaded=false;check(!WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"missing world column rejects without load");
  level.loaded=true;WorldShipRayClip.complete=false;
  check(!WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"missing shipyard geometry rejects");
  WorldShipRayClip.complete=true;WorldShipRayClip.blocked=true;
  check(!WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"world or hull voxel obstructs");
  WorldShipRayClip.blocked=false;
  check(WeaponSight.clear(mount,player,BlockPos.ZERO,hit),"visibility restored");
  check(level.worldReads==0&&level.worldWrites==0,"no real-world local coordinate reads or writes");
  ContraptionWeapons.clear();
  ServerLevel aboard=new ServerLevel();
  aboard.ship=new SimShip(91,new Matrix4d().translate(1000,30,0).rotateY(.4).translate(-1_000_000,-64,0));
  var carried=entity(aboard,201,new BlockPos(1_000_000,64,0),gun.defaultBlockState());
  WeaponMount onShip=ContraptionWeapons.at(carried,BlockPos.ZERO);
  ServerPlayer p=new ServerPlayer(aboard);Vec3 world=onShip.localPoint(hit);p.eye=world.add(0,0,-2);
  check(WeaponSight.clear(onShip,p,BlockPos.ZERO,hit),"ship transformed local hit uses world reach");
  check(WorldShipRayClip.skip==0&&WorldShipRayClip.targets.size()==1&&WorldShipRayClip.targets.get(0).id()==91,"mother ship kept in obstruction query");
  aboard.shipLoaded=false;
  check(ContraptionWeapons.resolve(aboard,onShip.address())==null,"persisted ShipData without loaded ship cannot operate");
  aboard.shipLoaded=true;
  aboard.ship=new SimShip(92,new Matrix4d());
  check(ContraptionWeapons.resolve(aboard,onShip.address())==null,"new ship at stale anchor cannot borrow identity");
  System.out.println("PASS production WeaponSight assertions="+count+" (native MC VoxelShape/clip/DDA; world/ship residency and clip service are explicit boundaries)");
 }
}

