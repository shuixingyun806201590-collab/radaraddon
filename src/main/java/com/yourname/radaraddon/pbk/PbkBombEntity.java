package com.yourname.radaraddon.pbk;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.munition.ClusterFlight;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/** Own server-authoritative game projectile. Vanilla arrow damage and physics never run. */
public final class PbkBombEntity extends AbstractArrow {
    private static final EntityDataAccessor<Integer> OPEN=SynchedEntityData.defineId(PbkBombEntity.class,EntityDataSerializers.INT);
    private final ClusterFlight flight = new ClusterFlight();
    private int life,opening;
    private long launchShip;
    private Vec3 target;
    private boolean finished;
    private int interpolationSteps;
    private double lerpX,lerpY,lerpZ;
    private float lerpYaw,lerpPitch;

    public PbkBombEntity(EntityType<? extends PbkBombEntity> type,Level level){
        super(type,level);setNoGravity(true);setSilent(true);pickup=Pickup.DISALLOWED;
    }
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(OPEN,0);}
    public boolean submunition(){return getType()==PbkContent.SUB_ENTITY;}
    public float opening(float partial){return entityData.get(OPEN)==0?0:Math.min(1,(entityData.get(OPEN)+partial)/PbkRules.OPEN_TICKS);}
    public void setLaunchShip(long id){launchShip=id;}
    public void setTarget(double x,double y,double z){if(Double.isFinite(x+y+z))target=new Vec3(x,y,z);}
    @Override protected ItemStack getPickupItem(){return ItemStack.EMPTY;}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){
        lerpX=x;lerpY=y;lerpZ=z;lerpYaw=yaw;lerpPitch=pitch;interpolationSteps=Math.max(1,steps);
    }
    @Override public void tick(){
        xo=getX();yo=getY();zo=getZ();yRotO=getYRot();xRotO=getXRot();
        baseTick();
        if(level().isClientSide){
            if(interpolationSteps>0){
                setPos(getX()+(lerpX-getX())/interpolationSteps,getY()+(lerpY-getY())/interpolationSteps,getZ()+(lerpZ-getZ())/interpolationSteps);
                setYRot(getYRot()+Mth.wrapDegrees(lerpYaw-getYRot())/interpolationSteps);setXRot(getXRot()+(lerpPitch-getXRot())/interpolationSteps);interpolationSteps--;
            }
            return;
        }
        if(!(level() instanceof ServerLevel sl)||!VsPhysics.isLiveLevel(sl))return;
        if(finished||++life>PbkRules.MAX_AGE||getY()<sl.getMinBuildHeight()-16){remove(RemovalReason.DISCARDED);return;}
        if(opening>0){
            entityData.set(OPEN,++opening);
            if(opening>=PbkRules.OPEN_TICKS){finished=true;remove(RemovalReason.DISCARDED);}
            return;
        }
        Vec3 old=position(),velocity=getDeltaMovement();
        if(!Double.isFinite(old.x+old.y+old.z+velocity.x+velocity.y+velocity.z)){remove(RemovalReason.DISCARDED);return;}
        // 吊舱/FCR 的 GPS 装定写在实体 persistentData（AirbornePgBoard.applyGps，可能晚于 configure）。
        if(!submunition()&&target==null){var n=getPersistentData();
            if(n.getBoolean("坐标模式")&&n.contains("target_x")&&n.contains("target_y")&&n.contains("target_z"))setTarget(n.getDouble("target_x"),n.getDouble("target_y"),n.getDouble("target_z"));}
        // Deliberately modest arcade steering; flight constants are game balance, not weapon simulation.
        if(!submunition()&&target!=null&&life>PbkRules.ARM_TICKS){
            Vec3 horizontal=new Vec3(target.x-old.x,0,target.z-old.z);
            if(horizontal.lengthSqr()>4){
                Vec3 desire=horizontal.normalize().scale(Math.max(.25,Math.min(1.2,velocity.horizontalDistance())));
                velocity=new Vec3(Mth.lerp(.025,velocity.x,desire.x),velocity.y,Mth.lerp(.025,velocity.z,desire.z));
            }
        }
        velocity=velocity.scale(submunition()?.985:.997).add(0,submunition()?-.04:-.018,0);
        if(velocity.lengthSqr()>64)velocity=velocity.normalize().scale(8);
        Vec3 next=old.add(velocity);
        long skip=life<Math.max(PbkRules.ARM_TICKS,BombDropSafe.fuseTicks(this))?launchShip:-1;
        boolean descending=!submunition()&&life>=Math.max(PbkRules.ARM_TICKS,BombDropSafe.fuseTicks(this))&&velocity.y<0;
        boolean targetHeight=descending&&target!=null&&new Vec3(next.x-target.x,0,next.z-target.z).lengthSqr()<144
                &&PbkRules.canOpen(life,velocity.y,next.y-target.y);
        if(!flight.ready(sl,this,old,next,descending?PbkRules.AIRBURST_HEIGHT:0,targetHeight)){life--;return;}
        var ray=PbkTrace.contact(sl,old,next,skip);
        if(ray==null||!ray.complete()){life--;return;}
        boolean split=targetHeight;
        if(descending&&ray.hit().miss()&&!split){
            var below=PbkTrace.contact(sl,next,next.add(0,-PbkRules.AIRBURST_HEIGHT,0),-1);
            if(below==null||!below.complete()){life--;return;}
            split=!below.hit().miss()||PbkTrace.waterBelow(sl,next,PbkRules.AIRBURST_HEIGHT);
        }
        flight.advanced();
        setDeltaMovement(velocity);
        if(!ray.hit().miss()){
            Vec3 hit=ray.hit().location();setPos(hit.x,hit.y,hit.z);
            if(submunition()){
                if(life>=SUB_ARM_TICKS){finished=true;PbkBlast.apply(this,hit.subtract(velocity.normalize().scale(.015)));}
                remove(RemovalReason.DISCARDED);
            }else if(life>=Math.max(PbkRules.ARM_TICKS,BombDropSafe.fuseTicks(this))){
                // 撞击开伞：退回命中点上游再抛（不生成在方块/船壳里），子弹药视为已解保——否则 15 枚全按哑弹丢弃。
                Vec3 back=velocity.lengthSqr()>1e-6?hit.subtract(velocity.normalize().scale(1.5)):hit.add(0,1.5,0);setPos(back.x,back.y,back.z);open(sl,true);}
            else {finished=true;remove(RemovalReason.DISCARDED);} // A release too low is a dud, not a carrier explosion.
            return;
        }
        setPos(next.x,next.y,next.z);
        setYRot((float)Math.toDegrees(Math.atan2(velocity.x,velocity.z)));
        setXRot((float)Math.toDegrees(Math.atan2(velocity.y,velocity.horizontalDistance())));
        hasImpulse=true;
        if(split)open(sl,false);
    }
    private static final int SUB_ARM_TICKS=3;
    private void open(ServerLevel sl,boolean impact){
        if(opening>0||finished)return;
        opening=1;entityData.set(OPEN,1);
        PbkEffects.burst(sl,position(),true);
        Vec3 inherited=getDeltaMovement().scale(.35);
        java.util.UUID shooter=com.yourname.radaraddon.campaign.CampaignCombat.owner(this);
        // A reproducible disk with varied azimuths, not fifteen overlapping copies at the origin.
        for(int i=0;i<PbkRules.SUBMUNITIONS;i++){
            double angle=i*2.399963229728653;double radius=.12+.34*Math.sqrt((i+.5)/PbkRules.SUBMUNITIONS);
            var sub=new PbkBombEntity(PbkContent.SUB_ENTITY,sl);sub.setOwner(getOwner());sub.setLaunchShip(launchShip);
            if(shooter!=null)sub.getPersistentData().putUUID(com.yourname.radaraddon.campaign.CampaignCbcHits.SHOOTER,shooter);
            sub.getPersistentData().putLong("launch_ship",launchShip);
            sub.setPos(getX()+Math.cos(angle)*.25,getY()-.15,getZ()+Math.sin(angle)*.25);
            sub.setDeltaMovement(inherited.add(Math.cos(angle)*radius,-.15-(i%3)*.03,Math.sin(angle)*radius));
            if(impact)sub.life=SUB_ARM_TICKS;sl.addFreshEntity(sub);
        }
    }
    @Override public void addAdditionalSaveData(CompoundTag n){
        super.addAdditionalSaveData(n);n.putInt("PbkLife",life);n.putInt("PbkOpening",opening);n.putBoolean("PbkFinished",finished);n.putLong("PbkLaunchShip",launchShip);
        if(target!=null){n.putDouble("PbkTargetX",target.x);n.putDouble("PbkTargetY",target.y);n.putDouble("PbkTargetZ",target.z);}
    }
    @Override public void readAdditionalSaveData(CompoundTag n){
        super.readAdditionalSaveData(n);life=Mth.clamp(n.getInt("PbkLife"),0,PbkRules.MAX_AGE+1);opening=Mth.clamp(n.getInt("PbkOpening"),0,PbkRules.OPEN_TICKS);
        finished=n.getBoolean("PbkFinished");launchShip=n.getLong("PbkLaunchShip");entityData.set(OPEN,opening);
        if(n.contains("PbkTargetX")&&n.contains("PbkTargetY")&&n.contains("PbkTargetZ"))setTarget(n.getDouble("PbkTargetX"),n.getDouble("PbkTargetY"),n.getDouble("PbkTargetZ"));
    }
}
