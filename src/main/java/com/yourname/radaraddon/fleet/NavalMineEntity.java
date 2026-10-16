package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Server-owned falling/bottom mine and moored contact mine; no missile flight or radar controller. */
public final class NavalMineEntity extends AbstractArrow {
 private static final EntityDataAccessor<Boolean> ARMED=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.BOOLEAN);
 private static final EntityDataAccessor<Integer> CABLE=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.INT);
 private static final EntityDataAccessor<Boolean> RAIL_DROP=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.BOOLEAN);
 public boolean railDrop(){return entityData.get(RAIL_DROP);}
 public void markRailDrop(){entityData.set(RAIL_DROP,true);}
 private final NavalMineState state=new NavalMineState();
 private BlockPos anchor;
 private Vec3 mooring;

 public NavalMineEntity(EntityType<? extends NavalMineEntity> type,Level level){super(type,level);pickup=Pickup.DISALLOWED;setBaseDamage(0);}
 public boolean contact(){return getType()==FleetRegistry.CONTACT_MINE.get();}
 public boolean armed(){return entityData.get(ARMED);}
 public double cableLength(){return entityData.get(CABLE)/1000.0;}
 @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(ARMED,false);entityData.define(RAIL_DROP,false);entityData.define(CABLE,0);}
 @Override protected ItemStack getPickupItem(){return ItemStack.EMPTY;}
 @Override public boolean isPickable(){return true;}
 @Override public void playerTouch(Player p){}
 @Override protected void onHitEntity(EntityHitResult hit){}
 @Override protected void onHitBlock(BlockHitResult hit){}
 @Override public void tick(){
  // AbstractArrow.tick would apply arrow impact/despawn logic. Mines use normal entity collision instead.
  baseTick();
  if(level().isClientSide)return;
  if(state.spent()){discard();return;}
  if(getY()<level().getMinBuildHeight()-32){discard();return;}
  BlockPos here=blockPosition();if(!level().hasChunkAt(here))return;
  boolean wet=level().getFluidState(here).is(FluidTags.WATER);
  if(contact()&&mooring==null&&wet&&tickCount%20==0)findAnchor();
  if(anchor!=null&&level().hasChunkAt(anchor)&&level().getBlockState(anchor).getCollisionShape(level(),anchor).isEmpty()){
   anchor=null;mooring=null;entityData.set(CABLE,0);state.invalidate();
  }
  boolean settled=contact()?mooring!=null:onGround();
  if(contact()&&mooring!=null&&wet){setPos(mooring);setDeltaMovement(Vec3.ZERO);}
  else {
   Vec3 v=getDeltaMovement().scale(wet?.82:.99).add(0,wet?-.015:-.045,0);
   if(!level().hasChunkAt(BlockPos.containing(position().add(v))))return;
   noPhysics=false;move(MoverType.SELF,v);setDeltaMovement(onGround()?Vec3.ZERO:v);
   if(!contact()&&!onGround()&&v.lengthSqr()>1e-6)com.yourname.radaraddon.BreadMissileVsSafety.alignLookToDir(this,v,false);
   if(!contact()&&onGround())setXRot(0);
  }
  entityData.set(ARMED,state.sample(contact(),wet,settled));
  if(armed()&&tickCount%4==Math.floorMod(getId(),4))detect();
 }
 private void findAnchor(){
  BlockPos origin=blockPosition();
  for(int i=1;i<=16;i++){
   BlockPos p=origin.below(i);if(!level().hasChunkAt(p))return;
   if(!level().getBlockState(p).getCollisionShape(level(),p).isEmpty()){
    anchor=p;mooring=new Vec3(getX(),getY(),getZ());entityData.set(CABLE,(int)Math.max(0,(getY()-p.getY()-1)*1000));return;
   }
  }
 }
 private void detect(){
  ServerLevel server=(ServerLevel)level();double radius=NavalMineRules.radius(contact());
  AABB search=getBoundingBox().inflate(radius);
  for(Entity e:server.getEntities(this,search,e->e.isAlive()&&!e.isSpectator()&&!(e instanceof NavalMineEntity))){
   if(!(e instanceof Boat)&&!(e instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity)
       &&!(contact()&&e instanceof LivingEntity))continue;
   // Entity bounds are the entity collision contract; VS bounds are only a coarse filter below.
   if(e.getBoundingBox().inflate(radius).contains(position())){detonate();return;}
  }
  for(Object ship:WeaponDestructionService.shipCandidates(server,search)){
   long id=VsPhysics.shipId(ship);
   for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
    if(x==0&&y==0&&z==0)continue;
    Vec3 end=position().add(new Vec3(x,y,z).normalize().scale(radius));
    WorldShipRayHit h=WorldShipRayClip.clipShip(server,id,position(),end);
    if(h!=null&&!h.miss()&&h.kind()==WorldShipRayKind.SHIP){detonate();return;}
   }
  }
 }
 private void detonate(){if(!state.claimDetonation())return;NavalWarhead.explode(this,position(),contact()?8:10);}
 @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){
  if(level().isClientSide||amount<=0||isInvulnerableTo(source))return false;
  if(armed())detonate();else discard();return true;
 }
 @Override public InteractionResult interact(Player player,InteractionHand hand){
  if(!player.getItemInHand(hand).isEmpty())return InteractionResult.PASS;
  if(armed()||!player.isShiftKeyDown()){
   if(!level().isClientSide)player.displayClientMessage(net.minecraft.network.chat.Component.translatable(armed()?"fleet.radaraddon.mine_armed":"fleet.radaraddon.mine_waiting"),true);
   return InteractionResult.sidedSuccess(level().isClientSide);
  }
  if(!level().mayInteract(player,blockPosition()))return InteractionResult.FAIL;
  if(getOwner()!=null&&getOwner()!=player&&!player.getAbilities().instabuild)return InteractionResult.PASS;
  if(!level().isClientSide){
   ItemStack stack=new ItemStack(contact()?FleetRegistry.CONTACT_AMMO.get():FleetRegistry.AMMO.get(FleetRound.MK62).get());
   if(!player.getInventory().add(stack))player.drop(stack,false);discard();
  }
  return InteractionResult.sidedSuccess(level().isClientSide);
 }
 @Override public void addAdditionalSaveData(CompoundTag n){super.addAdditionalSaveData(n);n.putBoolean("RailDrop",railDrop());n.putInt("NavalWetTicks",state.wetTicks());n.putBoolean("NavalSpent",state.spent());
  if(anchor!=null&&mooring!=null){n.putLong("NavalAnchor",anchor.asLong());n.putDouble("MoorX",mooring.x);n.putDouble("MoorY",mooring.y);n.putDouble("MoorZ",mooring.z);}}
 @Override public void readAdditionalSaveData(CompoundTag n){super.readAdditionalSaveData(n);entityData.set(RAIL_DROP,n.getBoolean("RailDrop"));state.restore(n.getBoolean("NavalSpent"));
  if(n.contains("NavalAnchor")){anchor=BlockPos.of(n.getLong("NavalAnchor"));mooring=new Vec3(n.getDouble("MoorX"),n.getDouble("MoorY"),n.getDouble("MoorZ"));
   if(!Double.isFinite(mooring.lengthSqr())||mooring.distanceToSqr(position())>400){anchor=null;mooring=null;}
   else entityData.set(CABLE,(int)Math.max(0,(mooring.y-anchor.getY()-1)*1000));}}
}
