package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

/** Server-owned short ride, followed by a separate empty-seat tumble. No VS structure or saved vehicle. */
public final class EscapeSeat extends Entity implements IEntityAdditionalSpawnData {
    private int age,empty=-1,steps;
    private float pitch,bank;
    private Vec3 target=Vec3.ZERO;
    public EscapeSeat(EntityType<? extends EscapeSeat> type,Level level){
        super(type,level);
        noPhysics=true;
        setNoGravity(true);
    }
    void prepare(Vec3 at,Vec3 velocity,float heading,float pitch,float bank){
        this.pitch=pitch;this.bank=bank;
        moveTo(at.x,at.y,at.z,heading,0);
        var drift=new Vec3(velocity.x,0,velocity.z).scale(.045);
        if(drift.lengthSqr()>6.25)drift=drift.normalize().scale(2.5);
        setDeltaMovement(drift);
    }
    public float age(float pt){return Math.max(0,age-1+pt);}
    public float pitch(float pt){return EscapeMotion.pitch(age(pt),pitch)+Math.max(0,empty+pt-1)*9;}
    public float bank(float pt){return EscapeMotion.bank(age(pt),bank)+Math.max(0,empty+pt-1)*5;}
    public boolean carrying(){return empty<0;}
    @Override public double getPassengersRidingOffset(){return .325;}
    @Override protected void positionRider(Entity passenger,Entity.MoveFunction move){
        super.positionRider(passenger,move);
        if(passenger instanceof LivingEntity rider){
            rider.setYBodyRot(getYRot());
            rider.resetFallDistance();
        }
    }
    @Override public void tick(){
        super.tick();
        age++;
        if(level().isClientSide){
            if(steps>0){setPos(position().lerp(target,1d/steps));steps--;}
            if(isVehicle())empty=-1;
            else if(empty>=0 || age>=EscapeMotion.RELEASE)empty++;
            return;
        }
        ServerLevel l=(ServerLevel)level();
        if(!(getFirstPassenger() instanceof ServerPlayer rider) || !rider.isAlive()){
            if(empty<0)empty=0;
            if(++empty>=42 || age>84){discard();return;}
            var v=getDeltaMovement().scale(.98).add(0,-.09,0);
            setDeltaMovement(v);setPos(position().add(v));
            if(l.hasChunkAt(blockPosition()) && !l.getBlockState(blockPosition()).getCollisionShape(l,blockPosition()).isEmpty())discard();
            return;
        }
        VsPhysics.clearShipDrag(rider);
        Vec3 prev=position(),v=getDeltaMovement();
        double drag=EscapeMotion.drag(age);
        v=new Vec3(v.x*drag,EscapeMotion.vertical(age,v.y),v.z*drag);
        setDeltaMovement(v);
        setPos(prev.add(v));
        positionRider(rider);
        if(age<=EscapeMotion.BURN)FlightEffect.send(l,FlightEffect.BOOST,prev,position());
        if(age>=EscapeMotion.RELEASE){
            empty=0;
            rider.stopRiding();
            if(rider.isPassenger()){empty=-1;return;}
            rider.setPos(getX(),getY(),getZ());
            rider.setDeltaMovement(v.scale(.6));
            rider.resetFallDistance();
            FlightEffect.send(l,FlightEffect.SEPARATE,position(),position());
            double yaw=Math.toRadians(getYRot());
            setDeltaMovement(.41*Math.sin(yaw),-.36,-.41*Math.cos(yaw));
            var canopy=ParachuteEntity.deploy(l,rider,ParachuteEntity.DEFAULT_COLOR,ParachuteEntity.ROUND);
            canopy.holdCutUntilReleased();
            if(!canopy.isAddedToWorld() || rider.getVehicle()!=canopy){
                canopy.discard();
                rider.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,1200,0,false,false));
            }
        }
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){
        target=new Vec3(x,y,z);
        this.steps=teleport?1:2;
        setYRot(yaw);
    }
    @Override public void writeSpawnData(FriendlyByteBuf buf){
        buf.writeVarInt(age);buf.writeInt(empty);buf.writeFloat(pitch);buf.writeFloat(bank);
    }
    @Override public void readSpawnData(FriendlyByteBuf buf){
        age=buf.readVarInt();empty=buf.readInt();pitch=buf.readFloat();bank=buf.readFloat();
    }
    @Override protected void defineSynchedData(){}
    @Override protected void readAdditionalSaveData(CompoundTag tag){}
    @Override protected void addAdditionalSaveData(CompoundTag tag){}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override public boolean isAttackable(){return false;}
    @Override public boolean isPickable(){return false;}
    @Override public boolean shouldRiderSit(){return true;}
}
