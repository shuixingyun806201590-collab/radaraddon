package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraftforge.network.NetworkHooks;

/** O-25 single-shot rocket. Separate from cruise/EO guidance and logical prototype rockets. */
public final class S25RocketEntity extends AbstractArrow {
    private static final EntityDataAccessor<Integer> AGE=SynchedEntityData.defineId(S25RocketEntity.class,EntityDataSerializers.INT);
    private double travelled;
    private int waiting;
    private boolean drowned;
    public S25RocketEntity(EntityType<? extends S25RocketEntity> type,Level level){
        super(type,level);pickup=Pickup.DISALLOWED;setNoGravity(true);setBaseDamage(0);
        getPersistentData().putInt(BreadMissileVsSafety.NBT_ARM_TICKS,S25OPhysics.ARM_TICKS);
    }
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(AGE,0);}
    public int flightAge(){return entityData.get(AGE);}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override protected ItemStack getPickupItem(){return ItemStack.EMPTY;}
    @Override public void tick(){
        if(!VsPhysics.isLiveLevel(level()))return;
        if(level().isClientSide){float y=getYRot(),p=getXRot();super.tick();FleetFlight.clientPose(this,y,p);return;}
        Vec3 before=MunitionKinematics.worldPos(this),velocity=MunitionKinematics.worldDelta(this);
        if(flightAge()>=S25OPhysics.MAX_AGE||travelled>=S25OPhysics.RANGE){discard();return;}
        // In a chunk-free tick vanilla's movement reads already expose resident blocks and fluids.
        drowned|=isInWater();
        double[] v=S25OPhysics.step(velocity.x,velocity.y,velocity.z,flightAge(),drowned);
        Vec3 next=before.add(v[0],v[1],v[2]);
        if(!com.yourname.radaraddon.world.RiderChunkGate.chunkFree()
                && !level().hasChunksAt(BlockPos.containing(before),BlockPos.containing(next))){
            com.yourname.radaraddon.WeaponFlightChunkSupport.pulse((ServerLevel)level(),this);
            if(++waiting>200)discard();return;
        }
        waiting=0;
        setDeltaMovement(MunitionKinematics.toEntityDir(this,new Vec3(v[0],v[1],v[2])));
        setNoGravity(true);super.tick();if(isRemoved())return;
        // AbstractArrow applies its .99 drag after moving; use only our rocket drag for the next step.
        setDeltaMovement(MunitionKinematics.toEntityDir(this,new Vec3(v[0],v[1],v[2])));
        entityData.set(AGE,flightAge()+1);
        travelled+=Math.min(64,before.distanceTo(MunitionKinematics.worldPos(this)));
        BreadMissileVsSafety.alignLookToDir(this,getDeltaMovement(),false);hasImpulse=true;
        if(inGround){burst(position());if(!isRemoved())discard();return;}
        // RV-style game fuze: descending, armed, five blocks above a known solid surface. Contact remains backup.
        if(BreadMissileVsSafety.isArmed(this)){
            Vec3 at=MunitionKinematics.worldPos(this);
            if(isInWater()){burst(at);return;}
            if(MunitionKinematics.worldDelta(this).y<-.02&&level().hasChunksAt(BlockPos.containing(at),BlockPos.containing(at.add(0,-5,0)))){
                var hit=level().clip(new ClipContext(at,at.add(0,-5,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
                if(hit.getType()!=HitResult.Type.MISS&&!BreadMissileVsSafety.isOwnShipBlast(this,hit.getLocation())){burst(at);return;}
            }
        }
        if(!drowned&&flightAge()<S25OPhysics.BURN_TICKS&&flightAge()%2==0){
            Vec3 dir=MunitionKinematics.worldDelta(this).normalize();
            Vec3 tail=MunitionKinematics.worldPos(this).subtract(dir.scale(1.70));
            var sl=(ServerLevel)level();
            for(var player:sl.players())if(player.distanceToSqr(tail)<256*256){
                sl.sendParticles(player,com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(),true,tail.x,tail.y,tail.z,1,0,0,0,0);
                sl.sendParticles(player,com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),true,tail.x,tail.y,tail.z,2,.07,.07,.07,.01);
            }
        }
    }
    @Override public void onHitBlock(BlockHitResult hit){if(!BreadMissileVsSafety.skipLaunchHit(this,hit)){burst(hit.getLocation());if(!level().isClientSide&&!isRemoved())discard();}}
    @Override public void onHitEntity(EntityHitResult hit){if(!BreadMissileVsSafety.skipLaunchHit(this,hit)){burst(MunitionKinematics.worldPos(this));if(!level().isClientSide&&!isRemoved())discard();}}
    private void burst(Vec3 hit){
        if(!(level() instanceof ServerLevel sl)||!BreadMissileVsSafety.isArmed(this))return;
        Vec3 at=com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(sl,hit);
        if(at==null)return;
        float power=S25OPhysics.POWER;
        if(!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(this,at,power))return;
        if(com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(sl,this,at.x,at.y,at.z,power)){
            com.yourname.radaraddon.munitions.AiCombatMass.onBurst(sl,at.x,at.y,at.z,power,this);
            if(isInWater()){
                com.yourname.radaraddon.torpedo.TorpedoExplosionEffects.particles(sl,at,true,1.3f);
                com.yourname.radaraddon.torpedo.TorpedoExplosionEffects.sound(sl,at,1.1f);
            }else{
                com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(sl,at.x,at.y,at.z,com.yourname.radaraddon.munitions.WeaponSpectacle.HANGDAN,power);
                var sound=net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(new net.minecraft.resources.ResourceLocation("radaraddon:new_rocket_explode"));
                if(sound!=null)sl.playSound(null,at.x,at.y,at.z,sound,net.minecraft.sounds.SoundSource.HOSTILE,12,.75f);
            }
        }
        com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(sl,getId());discard();
    }
    @Override public void addAdditionalSaveData(CompoundTag n){super.addAdditionalSaveData(n);n.putInt("S25Age",flightAge());n.putDouble("S25Travel",travelled);n.putBoolean("S25Wet",drowned);}
    @Override public void readAdditionalSaveData(CompoundTag n){super.readAdditionalSaveData(n);entityData.set(AGE,Math.max(0,n.getInt("S25Age")));double d=n.getDouble("S25Travel");travelled=Double.isFinite(d)?Math.max(0,d):S25OPhysics.RANGE;drowned=n.getBoolean("S25Wet");tickCount=flightAge();}
}
