package com.yourname.radaraddon.fleet;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/** Cosmetic lid with block collision/gravity, never an ammunition item or a damage source. */
public class FleetCapEntity extends Entity {
 private static final EntityDataAccessor<Integer> STYLE=SynchedEntityData.defineId(FleetCapEntity.class,EntityDataSerializers.INT);
 private BlockPos launcher=BlockPos.ZERO;
 private int cell;
 private int lerpSteps;
 private double lerpX,lerpY,lerpZ;
 private float lerpYaw,lerpPitch;
 @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){
  if(teleport){setPos(x,y,z);setYRot(yaw);setXRot(pitch);lerpSteps=0;return;}
  lerpX=x;lerpY=y;lerpZ=z;lerpYaw=yaw;lerpPitch=pitch;lerpSteps=Math.max(1,steps);
 }
 private void clientTick(){
  if(lerpSteps<=0)return;
  double t=1.0/lerpSteps;setPos(getX()+(lerpX-getX())*t,getY()+(lerpY-getY())*t,getZ()+(lerpZ-getZ())*t);
  setYRot(getYRot()+net.minecraft.util.Mth.wrapDegrees(lerpYaw-getYRot())*(float)t);
  setXRot(getXRot()+net.minecraft.util.Mth.wrapDegrees(lerpPitch-getXRot())*(float)t);lerpSteps--;
 }
 private long expires;
 public FleetCapEntity(EntityType<? extends FleetCapEntity> t,Level l){super(t,l);}
 @Override protected void defineSynchedData(){entityData.define(STYLE,0);}
 public void setup(FleetLauncherKind kind,int cell,BlockPos root,Vec3 pos,Vec3 dir,Vec3 lateral){
  entityData.set(STYLE,kind==FleetLauncherKind.ONIKS_TWIN?cell+1:0);this.cell=cell;launcher=root.immutable();expires=level().getGameTime()+600;
  setPos(pos);setDeltaMovement(dir.scale(.35).add(lateral.scale(.45)).add(0,.12,0));
  setYRot((float)Math.toDegrees(Math.atan2(dir.x,dir.z)));setXRot((float)Math.toDegrees(Math.asin(dir.y)));
 }
 public int style(){return entityData.get(STYLE);}
 public void setupDebris(int style,Vec3 pos,Vec3 velocity,Vec3 forward){
  entityData.set(STYLE,style==5?5:style==3?3:4);expires=level().getGameTime()+600;setPos(pos);setDeltaMovement(velocity);
  setYRot((float)Math.toDegrees(Math.atan2(forward.x,forward.z)));setXRot((float)Math.toDegrees(Math.asin(forward.y)));
  refreshDimensions();
 }
 @Override public EntityDimensions getDimensions(Pose pose){return style()==5?EntityDimensions.scalable(.55f,1.3f):style()==3?EntityDimensions.scalable(.5f,.5f):style()==4?EntityDimensions.scalable(.75f,.4f):super.getDimensions(pose);}
 @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(STYLE.equals(key))refreshDimensions();}
 @Override public boolean canBeHitByProjectile(){return false;}
 // Tiny collision boxes must not also shrink the launch-debris viewing distance.
 @Override public boolean shouldRenderAtSqrDistance(double distance){return FleetStageRules.visible(distance);}
 @Override public boolean isPickable(){return true;}
 @Override public void tick(){
  super.tick();if(level().isClientSide){clientTick();return;}
  if(level().getGameTime()>=expires){discard();return;}
  // Brief cosmetic clearance out of the coarse launcher cells, then ordinary block collision.
  noPhysics=tickCount<=4;Vec3 v=getDeltaMovement().add(0,-.04,0);move(MoverType.SELF,v);
  if(onGround())v=new Vec3(v.x*.6,0,v.z*.6);
  else {setXRot(getXRot()+7);setYRot(getYRot()+3);}
  setDeltaMovement(v.scale(.98));
  FleetStages.headDebrisExhaust(this);
 }
 @Override public InteractionResult interact(Player p,InteractionHand hand){
  if(style()>=3)return InteractionResult.PASS;
  if(level().isClientSide)return InteractionResult.SUCCESS;
  if(level().hasChunkAt(launcher)&&level().mayInteract(p,launcher)&&level().getBlockEntity(launcher) instanceof FleetLauncherBlockEntity be&&be.restoreCap(cell,getUUID()))return InteractionResult.CONSUME;
  return InteractionResult.PASS;
 }
 @Override protected void addAdditionalSaveData(CompoundTag n){n.putInt("Style",style());n.putLong("Launcher",launcher.asLong());n.putInt("Cell",cell);n.putLong("Expires",expires);}
 @Override protected void readAdditionalSaveData(CompoundTag n){entityData.set(STYLE,Math.max(0,Math.min(5,n.getInt("Style"))));launcher=BlockPos.of(n.getLong("Launcher"));cell=Math.max(0,Math.min(1,n.getInt("Cell")));expires=n.getLong("Expires");}
 @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
}
