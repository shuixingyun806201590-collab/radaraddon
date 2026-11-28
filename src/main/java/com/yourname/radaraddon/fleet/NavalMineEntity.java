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
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Server-owned buoyant mines and a moored contact mine; no missile flight or radar controller. */
public final class NavalMineEntity extends Projectile {
 private static final EntityDataAccessor<Boolean> ARMED=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.BOOLEAN);
 private static final EntityDataAccessor<Integer> CABLE=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.INT);
 private static final EntityDataAccessor<Boolean> RAIL_DROP=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.BOOLEAN);
 private static final EntityDataAccessor<java.util.Optional<BlockPos>> ANCHOR=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.OPTIONAL_BLOCK_POS);
 private static final EntityDataAccessor<Float> ANCHOR_HEIGHT=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.FLOAT);
 private static final EntityDataAccessor<Integer> DEPTH=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.INT);
 private static final EntityDataAccessor<Boolean> DEPTH_LIMITED=SynchedEntityData.defineId(NavalMineEntity.class,EntityDataSerializers.BOOLEAN);
 public int targetDepth(){return entityData.get(DEPTH);}
 public boolean depthLimited(){return entityData.get(DEPTH_LIMITED);}
 public boolean mayTuneDepth(Player player){
  if(player.isSpectator()||!level().mayInteract(player,blockPosition()))return false;
  if(player.getAbilities().instabuild)return true;
  CompoundTag ownerData=new CompoundTag();super.addAdditionalSaveData(ownerData);
  return !ownerData.hasUUID("Owner")||ownerData.getUUID("Owner").equals(player.getUUID());
 }
 public void adjustDepth(int step){
  if(level().isClientSide||Math.abs(step)!=1)return;
  entityData.set(DEPTH,Mth.clamp(targetDepth()+step,0,NavalMineDepth.MAX));
  surfaceTarget=Double.NaN;surfaceTicks=0;
 }
 public boolean railDrop(){return entityData.get(RAIL_DROP);}
 public void markRailDrop(){entityData.set(RAIL_DROP,true);}
 private final NavalMineState state=new NavalMineState();
 private boolean reachedSurface;
 private BlockPos anchor;
 private Vec3 mooring;
 private float anchorHeight=.6f,anchorSpeed,displayAnchor=Float.NaN,oldDisplayAnchor;

 private int interpolationSteps;
 private Vec3 interpolationTarget=Vec3.ZERO;
 private float interpolationYaw,interpolationPitch;
 private int surfaceTicks;
 private double surfaceTarget=Double.NaN;
 private long lastContactTick=-1;
 private int lastContactShips,lastContactUnknown;
 public NavalMineEntity(EntityType<? extends NavalMineEntity> type,Level level){super(type,level);}
 public boolean contact(){return getType()==FleetRegistry.CONTACT_MINE.get();}
 public boolean armed(){return entityData.get(ARMED);}
 public double bodyOffset(){return contact()?.5:.225;}
 private Vec3 mineCenter(){return position().add(0,bodyOffset(),0);}
 public double cableLength(){return entityData.get(CABLE)/1000.0;}
 public double cableLength(float partial){
  float h=Float.isNaN(displayAnchor)?entityData.get(ANCHOR_HEIGHT):Mth.lerp(partial,oldDisplayAnchor,displayAnchor);
  return entityData.get(ANCHOR).map(p->Math.max(0,Mth.lerp(partial,yo,getY())+bodyOffset()-p.getY()-h-.4)).orElse(cableLength());
 }
 @Override protected void defineSynchedData(){entityData.define(ARMED,false);entityData.define(DEPTH,0);entityData.define(DEPTH_LIMITED,false);entityData.define(RAIL_DROP,false);entityData.define(CABLE,0);entityData.define(ANCHOR,java.util.Optional.empty());entityData.define(ANCHOR_HEIGHT,.6f);}
 @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(ANCHOR.equals(key))displayAnchor=Float.NaN;}
 @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);}
 @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){
  if(teleport){setPos(x,y,z);setYRot(yaw);setXRot(pitch);interpolationSteps=0;return;}
  interpolationTarget=new Vec3(x,y,z);interpolationYaw=yaw;interpolationPitch=pitch;interpolationSteps=Math.max(1,steps);
 }
 private void interpolate(){
  if(Float.isNaN(displayAnchor))displayAnchor=entityData.get(ANCHOR_HEIGHT);
  oldDisplayAnchor=displayAnchor;displayAnchor+=(entityData.get(ANCHOR_HEIGHT)-displayAnchor)*.5f;
  if(interpolationSteps<=0)return;
  double t=1.0/interpolationSteps--;
  setPos(position().lerp(interpolationTarget,t));
  setYRot(getYRot()+Mth.wrapDegrees(interpolationYaw-getYRot())*(float)t);
  setXRot(getXRot()+Mth.wrapDegrees(interpolationPitch-getXRot())*(float)t);
 }
 @Override public boolean isPickable(){return true;}
 @Override public void playerTouch(Player p){}
 @Override protected void onHitEntity(EntityHitResult hit){}
 @Override protected void onHitBlock(BlockHitResult hit){}
 @Override public void tick(){
  // Projectile retains ownership/NBT without vanilla's forbidden AbstractArrow attack category.
  baseTick();
  if(!VS2ReflectionHelper.isLiveMinecraftLevel(level()))return;
  if(level().isClientSide){interpolate();return;}
  if(state.spent()){discard();return;}
  if(AiMk62Drop.expired(this,(ServerLevel)level())){discard();return;}
  AiMk62Drop.probeLand(this,(ServerLevel)level());
  if(AiMk62Drop.falling(this)){
   noPhysics=true;
   Vec3 fall=getDeltaMovement().add(0,-.035,0);
   setDeltaMovement(fall);
   setPos(position().add(fall));
   // #region agent log
   if(tickCount==1||tickCount==20){
    try{
     if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
      "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"M2\",\"location\":\"NavalMineEntity.tick\",\"message\":\"alive\",\"data\":{\"id\":"
       +getId()+",\"age\":"+tickCount+",\"y\":"+getY()+",\"wet\":"+level().getFluidState(blockPosition()).is(FluidTags.WATER)
       +"},\"timestamp\":"+System.currentTimeMillis()+"}\n",
      java.nio.charset.StandardCharsets.UTF_8,
      java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
    }catch(Throwable ignoredLog){}
   }
   // #endregion
   return;
  }
  // #region agent log
  if(getPersistentData().getBoolean(AiMk62Drop.TAG)&&(tickCount==20||tickCount==100)){
   try{
    if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
     "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"M3\",\"runId\":\"post-fix\",\"location\":\"NavalMineEntity.tick\",\"message\":\"post-fall\",\"data\":{\"id\":"
      +getId()+",\"age\":"+tickCount+",\"y\":"+getY()+",\"alive\":"+isAlive()+",\"wet\":"+level().getFluidState(blockPosition()).is(FluidTags.WATER)
      +"},\"timestamp\":"+System.currentTimeMillis()+"}\n",
     java.nio.charset.StandardCharsets.UTF_8,
     java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
   }catch(Throwable ignoredLog){}
  }
  // #endregion
  if(getY()<level().getMinBuildHeight()-32){discard();return;}
  BlockPos here=blockPosition();
  boolean resident=level().hasChunkAt(here);
  boolean freeDrop=!contact()&&!reachedSurface&&!onGround()&&com.yourname.radaraddon.world.RiderChunkGate.chunkFree();
  if(!resident&&!freeDrop){state.invalidate();entityData.set(ARMED,false);return;}
  boolean wet=resident&&level().getFluidState(here).is(FluidTags.WATER);
  if(wet||onGround()){reachedSurface=true;freeDrop=false;}
  if(contact()&&mooring==null&&wet&&tickCount%20==0)findAnchor();
  if(anchor!=null&&level().hasChunkAt(anchor)&&level().getBlockState(anchor).getCollisionShape(level(),anchor).isEmpty()){
   anchor=null;mooring=null;entityData.set(CABLE,0);entityData.set(ANCHOR,java.util.Optional.empty());
  }
  if(wet&&(surfaceTicks++%10==0)){
   NavalMineDepth target=NavalMineDepth.resolve(level(),getBoundingBox(),(contact()?.65:.18)+bodyOffset(),targetDepth());
   surfaceTarget=target.feet();entityData.set(DEPTH_LIMITED,target.limited());
  }
  if(!wet){surfaceTicks=0;surfaceTarget=Double.NaN;}
  if(anchor!=null&&level().hasChunkAt(anchor)){
   anchorSpeed=(anchorSpeed-.035f)*.92f;
   anchorHeight=Math.max(.6f,anchorHeight+anchorSpeed);
   if(anchorHeight<=.6f)anchorSpeed=0;
   entityData.set(ANCHOR_HEIGHT,anchorHeight);
  }
  entityData.set(ARMED,state.sample(contact(),wet));
  // Observe hull contact before the collision solver can push a mine out of the hull.
  // An early unarmed bump changes no fuse flag; the same mine is checked once it arms.
  if(armed()&&(contact()||tickCount%4==Math.floorMod(getId(),4))){
   detect();if(isRemoved()||state.spent())return;
  }
  {
   Vec3 v=getDeltaMovement();
   if(wet){
    double lift=Double.isFinite(surfaceTarget)?Mth.clamp((surfaceTarget-getY())*.025,-.035,.035):0;
    v=new Vec3(v.x*.91,v.y*.84+lift,v.z*.91);
    if(contact()&&mooring!=null)v=v.add(Mth.clamp((mooring.x-getX())*.025,-.03,.03),0,Mth.clamp((mooring.z-getZ())*.025,-.03,.03));
   }else v=v.scale(.99).add(0,-.045,0);
   if(!freeDrop&&!level().hasChunkAt(BlockPos.containing(position().add(v))))return;
   noPhysics=false;move(MoverType.SELF,v);
   setDeltaMovement(new Vec3(horizontalCollision?0:v.x,verticalCollision?0:v.y,horizontalCollision?0:v.z));
   if(!contact()){
    if(wet||onGround())setXRot(getXRot()+Mth.wrapDegrees(-getXRot())*.12f);
    else if(v.lengthSqr()>1e-6){float pitch=(float)Math.toDegrees(Math.atan2(v.y,v.horizontalDistance()));setXRot(getXRot()+Mth.wrapDegrees(pitch-getXRot())*.12f);}
   }else if(!wet&&!onGround()&&railDrop())setXRot(getXRot()-2.4f);
   else if(wet)setXRot(getXRot()+Mth.wrapDegrees(-getXRot())*.12f);
  }
  if(anchor!=null)entityData.set(CABLE,(int)Math.max(0,(getY()+bodyOffset()-anchor.getY()-1)*1000));
 }
 private void findAnchor(){
  BlockPos origin=blockPosition();
  for(int i=1;i<=16;i++){
   BlockPos p=origin.below(i);if(!level().hasChunkAt(p))return;
   if(!level().getBlockState(p).getCollisionShape(level(),p).isEmpty()){
    anchor=p;entityData.set(ANCHOR,java.util.Optional.of(p));mooring=new Vec3(getX(),getY(),getZ());
    anchorHeight=(float)Math.max(.6,getY()+bodyOffset()-.4-p.getY());anchorSpeed=0;entityData.set(ANCHOR_HEIGHT,anchorHeight);
    entityData.set(CABLE,(int)Math.max(0,(getY()+bodyOffset()-p.getY()-1)*1000));return;
   }
  }
 }
 private void detect(){
  ServerLevel server=(ServerLevel)level();double radius=NavalMineRules.radius(contact());
  AABB search=getBoundingBox().inflate(radius);
  lastContactTick=server.getGameTime();lastContactShips=0;lastContactUnknown=0;
  for(Entity e:server.getEntities(this,search,e->e.isAlive()&&!e.isSpectator()&&!(e instanceof NavalMineEntity))){
   if(!(e instanceof Boat)&&!(e instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity)
       &&!(contact()&&e instanceof LivingEntity))continue;
   // Entity bounds are the entity collision contract; VS bounds are only a coarse filter below.
   if(e.getBoundingBox().inflate(radius).contains(mineCenter())){detonate();return;}
  }
  for(Object ship:WeaponDestructionService.shipCandidates(server,search)){
   lastContactShips++;
   int contactResult=NavalMineContact.ship(server,ship,mineCenter(),radius);
   if(contactResult>0){detonate();return;}
   if(contactResult<0)lastContactUnknown++;
  }
 }
 private void detonate(){if(!state.claimDetonation())return;NavalWarhead.explode(this,mineCenter(),contact()?8:10);}
 @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){
  if(level().isClientSide||amount<=0||isInvulnerableTo(source))return false;
  if(armed())detonate();else discard();return true;
 }
 @Override public InteractionResult interact(Player player,InteractionHand hand){
  if(!player.getItemInHand(hand).isEmpty())return InteractionResult.PASS;
  if(!level().isClientSide)com.yourname.radaraddon.RadarAddonMod.LOGGER.info(
      "[naval-mine] inspect id={} armed={} spent={} wetTicks={} lastCheckAge={} ships={} unknown={} pos={}",
      getId(),armed(),state.spent(),state.wetTicks(),lastContactTick<0?-1:level().getGameTime()-lastContactTick,
      lastContactShips,lastContactUnknown,position());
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
 @Override public void addAdditionalSaveData(CompoundTag n){super.addAdditionalSaveData(n);n.putBoolean("RailDrop",railDrop());n.putInt("NavalTargetDepth",targetDepth());n.putInt("NavalWetTicks",state.wetTicks());n.putBoolean("NavalSpent",state.spent());
  if(reachedSurface)n.putBoolean("NavalReachedSurface",true);
  if(anchor!=null&&mooring!=null){n.putLong("NavalAnchor",anchor.asLong());n.putFloat("NavalAnchorHeight",anchorHeight);n.putFloat("NavalAnchorSpeed",anchorSpeed);n.putDouble("MoorX",mooring.x);n.putDouble("MoorY",mooring.y);n.putDouble("MoorZ",mooring.z);}}
 @Override public void readAdditionalSaveData(CompoundTag n){super.readAdditionalSaveData(n);entityData.set(RAIL_DROP,n.getBoolean("RailDrop"));entityData.set(DEPTH,Mth.clamp(n.getInt("NavalTargetDepth"),0,NavalMineDepth.MAX));state.restore(n.getBoolean("NavalSpent"));
  reachedSurface=n.getBoolean("NavalReachedSurface")||n.getInt("NavalWetTicks")>0||n.contains("NavalAnchor")||onGround();
  if(n.contains("NavalAnchor")){anchor=BlockPos.of(n.getLong("NavalAnchor"));mooring=new Vec3(n.getDouble("MoorX"),n.getDouble("MoorY"),n.getDouble("MoorZ"));
   anchorHeight=n.contains("NavalAnchorHeight")?n.getFloat("NavalAnchorHeight"):.6f;anchorSpeed=n.getFloat("NavalAnchorSpeed");
   if(!Float.isFinite(anchorHeight)||!Float.isFinite(anchorSpeed)){anchorHeight=.6f;anchorSpeed=0;}
   anchorHeight=Mth.clamp(anchorHeight,.6f,32);anchorSpeed=Mth.clamp(anchorSpeed,-.5f,0);entityData.set(ANCHOR_HEIGHT,anchorHeight);
   if(!Double.isFinite(mooring.lengthSqr())||Math.pow(mooring.x-getX(),2)+Math.pow(mooring.z-getZ(),2)>400){anchor=null;mooring=null;}
   else {entityData.set(ANCHOR,java.util.Optional.of(anchor));entityData.set(CABLE,(int)Math.max(0,(getY()+bodyOffset()-anchor.getY()-1)*1000));}}}
}
