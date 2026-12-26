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
    private Vec3 launchOrigin,launchVelocity;
    private boolean localRide;
    private long originId;
    private Object originHull;
    void airframe(long id,Object hull){originId=id;originHull=hull;}
    // A steep climb can carry the original canopy into the planned release point.
    // Only inspect that same VS instance, never load chunks or edit the player's blocks.
    private boolean insideAirframe(){
        if(originHull==null || VsPhysics.loadedShipById(level(),originId)!=originHull)return false;
        var at=position().add(0,1,0);
        var local=VsPhysics.pointToLocal(originHull,at,false);
        var bounds=VsPhysics.localBounds(originHull);
        if(local!=null && bounds!=null)return bounds.inflate(1.6).contains(local);
        var box=VsPhysics.worldBounds(originHull);
        return box!=null && box.inflate(1.6).contains(at);
    }
    // Both entity section managers must track this no-save entity even with terrain suspended.
    @Override public boolean isAlwaysTicking(){return true;}
    public int rideTickIndex(){return age;}
    public Vec3 launchOrigin(){return launchOrigin;}
    @Override protected void addPassenger(Entity passenger){
        super.addPassenger(passenger);
        if(level().isClientSide && passenger instanceof net.minecraft.world.entity.player.Player player && player.isLocalPlayer() && !localRide){
            localRide=true;
            VsPhysics.clearShipDrag(passenger);
            positionRider(passenger);
            passenger.setOldPosAndRot();
        }
    }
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
        launchOrigin=at;
        launchVelocity=drift;
        setDeltaMovement(drift);
    }
    public float age(float pt){return Math.max(0,age-1+pt);}
    public float pitch(float pt){return EscapeMotion.pitch(age(pt),pitch)+Math.max(0,empty+pt-1)*9;}
    public float bank(float pt){return EscapeMotion.bank(age(pt),bank)+Math.max(0,empty+pt-1)*5;}
    public boolean carrying(){return empty<0;}
    /** Only the actual passenger, and only until the separation tick. No player flags survive the ride. */
    public static boolean carryingPilot(Entity entity){
        return entity.getVehicle() instanceof EscapeSeat seat && seat.carrying() && !seat.isRemoved()
                && seat.getFirstPassenger()==entity && entity.isAlive();
    }
    @Override public double getPassengersRidingOffset(){return .325;}
    @Override protected void positionRider(Entity passenger,Entity.MoveFunction move){
        super.positionRider(passenger,move);
        if(passenger instanceof LivingEntity rider){
            rider.setYBodyRot(getYRot());
            rider.resetFallDistance();
        }
    }
    @Override public void tick(){
        // Kinematic, no portal or fluid interaction. Entity.baseTick reads terrain on this path.
        firstTick=false;
        if(level().isClientSide && localRide && isVehicle() && launchOrigin!=null){
            // Do not chase delayed lerp/velocity packets. The server owns separation.
            if(age<EscapeMotion.RELEASE){
                setPos(ridePoint(++age));
            }else if(steps>0 && target.y>getY() && target.y>ridePoint(EscapeMotion.RELEASE).y+1){
                // Follow a server clearance extension without rewinding for late ascent packets.
                setPos(position().lerp(target,1d/steps));steps--;
            }
            return;
        }
        age++;
        if(level().isClientSide){
            if(steps>0){setPos(position().lerp(target,1d/steps));steps--;}
            if(isVehicle())empty=-1;
            else if(empty>=0 || age>=EscapeMotion.RELEASE)empty++;
            return;
        }
        ServerLevel l=(ServerLevel)level();
        if(launchOrigin==null || !(getFirstPassenger() instanceof ServerPlayer rider) || !rider.isAlive()){
            if(empty<0)empty=0;
            if(++empty>=42 || age>84){discard();return;}
            var v=getDeltaMovement().scale(.98).add(0,-.09,0);
            setDeltaMovement(v);setPos(position().add(v));
            if(l.hasChunkAt(blockPosition()) && !l.getBlockState(blockPosition()).getCollisionShape(l,blockPosition()).isEmpty())discard();
            return;
        }
        VsPhysics.clearShipDrag(rider);
        Vec3 prev=position(),next=age<=EscapeMotion.RELEASE?ridePoint(age):age<=EscapeMotion.RELEASE+16?prev.add(0,3,0):prev;
        Vec3 v=next.subtract(prev);
        setDeltaMovement(v);
        setPos(next);
        // ServerLevel.tickPassenger will position the rider once, after their tick.
        if(age<=EscapeMotion.BURN)FlightEffect.sendExcept(l,FlightEffect.BOOST,prev,position(),rider);
        if(age>=EscapeMotion.RELEASE){
            if(age<EscapeMotion.RELEASE+16 && insideAirframe())return;
            originHull=null;
            empty=0;
            positionRider(rider);
            rider.removeVehicle();
            if(rider.isPassenger()){empty=-1;return;}
            l.getChunkSource().broadcast(this,new net.minecraft.network.protocol.game.ClientboundSetPassengersPacket(this));
            rider.setDeltaMovement(age>EscapeMotion.RELEASE?Vec3.ZERO:v.scale(.6));
            rider.resetFallDistance();
            FlightEffect.send(l,FlightEffect.SEPARATE,position(),position());
            double yaw=Math.toRadians(getYRot());
            setDeltaMovement(.41*Math.sin(yaw),-.36,-.41*Math.cos(yaw));
            var canopy=ParachuteEntity.deploy(l,rider,ParachuteEntity.DEFAULT_COLOR,ParachuteEntity.ROUND);
            canopy.holdCutUntilReleased();
            if(!canopy.isAddedToWorld() || rider.getVehicle()!=canopy){
                canopy.discard();
                rider.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,1200,0,false,false));
            }else canopy.markEjection(rider);
        }
    }
    private Vec3 ridePoint(int tick){
        double drift=EscapeMotion.drift(tick);
        return launchOrigin.add(launchVelocity.x*drift,EscapeMotion.rise(tick),launchVelocity.z*drift);
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){
        target=new Vec3(x,y,z);
        this.steps=teleport?1:2;
        setYRot(yaw);
    }
    @Override public void writeSpawnData(FriendlyByteBuf buf){
        buf.writeVarInt(age);buf.writeInt(empty);buf.writeFloat(pitch);buf.writeFloat(bank);
        buf.writeBoolean(launchOrigin!=null);
        if(launchOrigin!=null){
            buf.writeDouble(launchOrigin.x);buf.writeDouble(launchOrigin.y);buf.writeDouble(launchOrigin.z);
            buf.writeDouble(launchVelocity.x);buf.writeDouble(launchVelocity.z);
        }
    }
    @Override public void readSpawnData(FriendlyByteBuf buf){
        age=buf.readVarInt();empty=buf.readInt();pitch=buf.readFloat();bank=buf.readFloat();
        if(buf.readBoolean()){
            launchOrigin=new Vec3(buf.readDouble(),buf.readDouble(),buf.readDouble());
            launchVelocity=new Vec3(buf.readDouble(),0,buf.readDouble());
        }
        setOldPosAndRot();
    }
    @Override protected void defineSynchedData(){}
    @Override protected void readAdditionalSaveData(CompoundTag tag){}
    @Override protected void addAdditionalSaveData(CompoundTag tag){}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override public boolean isAttackable(){return false;}
    @Override public boolean isPickable(){return false;}
    @Override public boolean shouldRiderSit(){return true;}
}
