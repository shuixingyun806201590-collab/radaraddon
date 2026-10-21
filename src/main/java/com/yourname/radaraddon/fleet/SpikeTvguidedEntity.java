package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.bread.entity.TvguidedtansheEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.world.phys.*;
public class SpikeTvguidedEntity extends TvguidedtansheEntity {
    private static final EntityDataAccessor<Integer> AGE=SynchedEntityData.defineId(SpikeTvguidedEntity.class,EntityDataSerializers.INT);
    public SpikeTvguidedEntity(EntityType<? extends SpikeTvguidedEntity> t,Level l){super(t,l);}
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(AGE,0);}
    public int flightAge(){return entityData.get(AGE);}
    @Override public void tick(){float previousYaw=getYRot(),previousPitch=getXRot();super.tick();
     if(level().isClientSide){FleetFlight.clientPose(this,previousYaw,previousPitch);return;}
     if(!isRemoved()){
     com.yourname.radaraddon.munition.MissileBurnout.tick(this);
     if(getPersistentData().getLong("radaraddon_flight_step")!=level().getGameTime()
        && !com.yourname.radaraddon.guidance.GuidanceAuthority.ownsSteering(this))
         FleetFlight.hold(this);
     entityData.set(AGE,flightAge()+1);FleetExhaust.tick(this);
    }}
    @Override public void addAdditionalSaveData(CompoundTag n){super.addAdditionalSaveData(n);n.putInt("FleetFlightAge",flightAge());}
    @Override public void readAdditionalSaveData(CompoundTag n){super.readAdditionalSaveData(n);entityData.set(AGE,Math.max(0,n.getInt("FleetFlightAge")));}
    @Override public void onHitEntity(EntityHitResult h){if(!com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this,h)){Vec3 at=com.yourname.radaraddon.flight.MunitionKinematics.worldPos(this);burst(at);stopDud(at);}}
    @Override public void onHitBlock(BlockHitResult h){if(!com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this,h)){burst(h.getLocation());stopDud(h.getLocation());}}
    /** Same as the fleet rounds: an unarmed hit (SpikeWarhead returns) must not leave the round flying on through the hull. */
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
     if(p==null){discard();return;}
     com.yourname.radaraddon.bread.procedures.AgmexplodeProcedure.execute(level(),p.x,p.y,p.z,this);
    }
}
