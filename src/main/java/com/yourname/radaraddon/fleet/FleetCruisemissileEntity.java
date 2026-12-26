package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.world.phys.*;
public class FleetCruisemissileEntity extends CruisemissiletansheEntity {
    private static final EntityDataAccessor<Integer> AGE=SynchedEntityData.defineId(FleetCruisemissileEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DETACHED=SynchedEntityData.defineId(FleetCruisemissileEntity.class,EntityDataSerializers.INT);
    public FleetCruisemissileEntity(EntityType<? extends FleetCruisemissileEntity> t,Level l){super(t,l);}
    public FleetRound round(){
        if(getType()==FleetRegistry.ONIKS.get())return FleetRound.ONIKS;
        if(getType()==FleetRegistry.TERMIT.get())return FleetRound.TERMIT;
        if(getType()==FleetRegistry.KH38MT.get())return FleetRound.KH38MT;
        if(getType()==FleetRegistry.ESSM.get())return FleetRound.ESSM;
        if(getType()==FleetRegistry.SM6.get())return FleetRound.SM6;
        if(getType()==FleetRegistry.LD10.get())return FleetRound.LD10;
        if(getType()==FleetRegistry.KH58.get())return FleetRound.KH58;
        if(getType()==FleetRegistry.KH31P.get())return FleetRound.KH31P;
        if(getType()==FleetRegistry.AIR_MEDIUM_ANTISHIP.get())return FleetRound.AIR_MEDIUM_ANTISHIP;
        if(getType()==FleetRegistry.KH35U.get())return FleetRound.KH35U;
        if(getType()==FleetRegistry.KH32.get())return FleetRound.KH32;
        if(getType()==FleetRegistry.VIKHR.get())return FleetRound.VIKHR;
        if(getType()==FleetRegistry.AIM54.get())return FleetRound.AIM54;
        if(getType()==FleetRegistry.AIM260.get())return FleetRound.AIM260;
        if(getType()==FleetRegistry.R37M.get())return FleetRound.R37M;
        if(getType()==FleetRegistry.S400_40N6.get())return FleetRound.S400_40N6;
        if(getType()==FleetRegistry.S400_48N6.get())return FleetRound.S400_48N6;
        if(getType()==FleetRegistry.S400_9M96E2.get())return FleetRound.S400_9M96E2;
        if(getType()==FleetRegistry.PAC2.get())return FleetRound.PAC2;
        if(getType()==FleetRegistry.PAC3_MSE.get())return FleetRound.PAC3_MSE;
        return FleetRound.HARPOON;
    }
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(AGE,0);entityData.define(DETACHED,0);}
    public int detached(){return entityData.get(DETACHED);}
    public void detach(int bits){entityData.set(DETACHED,detached()|bits);}
    public int flightAge(){return entityData.get(AGE);}
    @Override public void tick(){float previousYaw=getYRot(),previousPitch=getXRot();if(!level().isClientSide&&round().antiRadiation())FleetArmGuidance.beforeTick(this);
     if(!level().isClientSide)FleetAimPoint.guard(this,level().getMinBuildHeight()); // ONX-1: no flight at a floor/default point
     super.tick();
     if(level().isClientSide){FleetFlight.clientPose(this,previousYaw,previousPitch);return;}
     if(!isRemoved()){
     com.yourname.radaraddon.munition.MissileBurnout.tick(this);
     if(getPersistentData().getLong("radaraddon_flight_step")!=level().getGameTime()
        && !(round()==FleetRound.VIKHR && com.yourname.radaraddon.eo.OpticalWeaponService.owns(this))
        && !com.yourname.radaraddon.guidance.GuidanceAuthority.ownsSteering(this))
         FleetFlight.hold(this);
     entityData.set(AGE,flightAge()+1);FleetStages.tick(this);FleetExhaust.tick(this);
    }}
    @Override public void addAdditionalSaveData(CompoundTag n){super.addAdditionalSaveData(n);n.putInt("FleetFlightAge",flightAge());n.putInt("FleetDetached",detached());}
    @Override public void readAdditionalSaveData(CompoundTag n){super.readAdditionalSaveData(n);entityData.set(AGE,Math.max(0,n.getInt("FleetFlightAge")));entityData.set(DETACHED,n.getInt("FleetDetached")&3);}
    // Entity hits burst at the round, not at EntityHitResult.getLocation() (the struck entity's origin, which for an
    // entity carried by a VS ship can be in another frame: pod GPS shots detonated 3e7 blocks away, user 10-21).
    @Override public void onHitEntity(EntityHitResult h){if(!com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this,h)){Vec3 at=com.yourname.radaraddon.flight.MunitionKinematics.worldPos(this);FleetBurstDiag.hit(this,h);burst(at);stopDud(at);}else if(tickCount>40)FleetBurstDiag.gate(this,h.getLocation(),"own_ship_hit_entity");}
    @Override public void onHitBlock(BlockHitResult h){if(!com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this,h)){burst(h.getLocation());stopDud(h.getLocation());}else if(tickCount>40)FleetBurstDiag.gate(this,h.getLocation(),"own_ship_hit_block");}
    /** A real hit the warhead refused (unarmed, drop fuse): the round breaks up there. onHit never calls super, so
     *  without this it kept its speed and flew on through the hull (user 10-21). The runtime-owned impact waits. */
    private void stopDud(Vec3 hit){
     if(level().isClientSide||isRemoved()||com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(this)
        ||com.yourname.radaraddon.BreadMissileVsSafety.isOwnShipBlast(this,hit))return;
     FleetBurstDiag.gate(this,hit,"dud_stop");
     if(level() instanceof net.minecraft.server.level.ServerLevel sl)com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(sl,getId());
     discard();
    }
    private void burst(Vec3 hit){
     if(level().isClientSide)return;
     Vec3 p=FleetBurstDiag.nearRound(this,com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level(),hit));
     if(p==null){FleetBurstDiag.gate(this,hit,"no_world_point");discard();return;}
     if(round()==FleetRound.KH58){
      // #region agent log
      try{
       if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
        "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"K1\",\"runId\":\"post-fix\",\"location\":\"FleetCruisemissileEntity.burst\",\"message\":\"kh58-hangdan\",\"data\":{\"x\":"
         +p.x+",\"y\":"+p.y+",\"z\":"+p.z+"},\"timestamp\":"+System.currentTimeMillis()+"}\n",
        java.nio.charset.StandardCharsets.UTF_8,
        java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
      }catch(Throwable ignoredLog){}
      // #endregion
      com.yourname.radaraddon.bread.procedures.BombexplodeProcedure.execute(level(),p.x,p.y,p.z,this);return;
     }
     if(round().airDefense()||round().antiRadiation()||round()==FleetRound.KH38MT||round()==FleetRound.VIKHR){NavalWarhead.explode(this,p,round().power);return;}
     com.yourname.radaraddon.bread.procedures.BombexplodeProcedure.execute(level(),p.x,p.y,p.z,this);
    }
}
