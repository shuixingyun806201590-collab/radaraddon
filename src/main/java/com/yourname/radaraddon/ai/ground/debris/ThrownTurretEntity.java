package com.yourname.radaraddon.ai.ground.debris;

import java.util.UUID;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.vehicle.wheel.WheelDebrisGround;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

/**
 * Physical, unarmed snapshot of the real assembled turret. Never a Create contraption, VS ship, container or block entity holder.
 * Position and quaternion follow the thrown-wheel synchronization pattern. Five game minutes, 64 loaded wrecks, up to 4096 visual cells with bounded collision samples;
 * expiry survives unload/reload and elapsed unloaded time. Snapshot version, pose and motion are validated before use.
 */
public final class ThrownTurretEntity extends Entity implements IEntityAdditionalSpawnData {
    public static final int LIFETIME=20*300;
    private static final EntityDataAccessor<Float> QW=SynchedEntityData.defineId(ThrownTurretEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> QX=SynchedEntityData.defineId(ThrownTurretEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> QY=SynchedEntityData.defineId(ThrownTurretEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> QZ=SynchedEntityData.defineId(ThrownTurretEntity.class,EntityDataSerializers.FLOAT);
    private TurretDebrisSnapshot snapshot;
    private TurretDebrisBody body;
    private WheelDebrisGround ground;
    private boolean invalid;
    private long expiresAt,sourceShip,smokeUntil;
    void startSmoke(){smokeUntil=level().getGameTime()+600;}
    private void smoke(long gameTime,int age){
        long left=smokeUntil-gameTime;
        if(left<=0 || left>600 || age%(left>400?2:5)!=0)return;
        var rng=level().random;
        double x=getX()+rng.nextGaussian()*.85,z=getZ()+rng.nextGaussian()*.85,y=getY()+1.35;
        var type=left>240&&rng.nextBoolean()?MianbaosModernwarfareModParticleTypes.SHELLRACKEXPLODEPRACTICLEBLACKSMALL:
                MianbaosModernwarfareModParticleTypes.SHELLRACKEXPLODEPRACTICLEGRAY;
        if(type.isPresent())level().addParticle(type.get(),x,y,z,rng.nextGaussian()*.035,.28+rng.nextDouble()*.25,rng.nextGaussian()*.035);
        if(left>530 && MianbaosModernwarfareModParticleTypes.SHELLRACKEXPLODEPRACTICLEORANGESMALL.isPresent())
            level().addParticle(MianbaosModernwarfareModParticleTypes.SHELLRACKEXPLODEPRACTICLEORANGESMALL.get(),x,y-.35,z,0,.24,0);
    }
    private CompoundTag visualSnapshot(){
        CompoundTag data=snapshot.save();
        if(smokeUntil>0)data.putLong("HullSmokeUntil",smokeUntil);
        return data;
    }
    private UUID sourceGun;
    private int lerpSteps,soundWait;
    private double lerpX,lerpY,lerpZ;
    private final float[] display={1,0,0,0},previous={1,0,0,0};

    public ThrownTurretEntity(EntityType<? extends ThrownTurretEntity> type,Level level) {
        super(type,level);noPhysics=true;
    }
    void initialize(TurretDebrisSnapshot snapshot,Vec3 center,Vec3 velocity,Vec3 angular,long sourceShip,UUID sourceGun) {
        this.snapshot=snapshot;this.sourceShip=sourceShip;this.sourceGun=sourceGun;
        body=new TurretDebrisBody(snapshot.points());
        body.launch(center.x,center.y,center.z,velocity.x,velocity.y,velocity.z,angular.x,angular.y,angular.z);
        setPos(center);expiresAt=level().getGameTime()+LIFETIME;syncPose();
    }
    public TurretDebrisSnapshot snapshot(){return snapshot;}
    /** Already sent in the visual snapshot. Only a hull has a positive smoke deadline, even after it expires. */
    public long hullSmokeUntil(){return smokeUntil;}
    /** Server provenance for checking the physical handover. These fields do not travel over the network. */
    public long sourceShipId(){return sourceShip;}
    public UUID sourceGunId(){return sourceGun;}

    private boolean replayProxy(){
        return level().isClientSide() && !isAddedToWorld() && !isRemoved() && snapshot!=null;
    }

    /** An unregistered playback double has no tracker. Its source poses are already interpolated, in XYZW order. */
    public void setReplayRotation(float x,float y,float z,float w){
        if(!replayProxy())return;
        float n=x*x+y*y+z*z+w*w;
        if(!Float.isFinite(n) || n<1e-8f)return;
        float inv=(float)(1.0/Math.sqrt(n));
        display[0]=w*inv;display[1]=x*inv;display[2]=y*inv;display[3]=z*inv;
        System.arraycopy(display,0,previous,0,4);
    }

    public void setReplaySmokeUntil(long tick){
        if(replayProxy() && smokeUntil>0)smokeUntil=Math.max(0L,tick);
    }

    /** Called once per recorded source tick, never per rendered frame. Uses the live hull emitter. */
    public void emitReplaySmoke(long gameTime,int age){
        if(replayProxy() && smokeUntil>0 && gameTime>=0 && age>0)smoke(gameTime,age);
    }

    @Override protected void defineSynchedData(){entityData.define(QW,1f);entityData.define(QX,0f);entityData.define(QY,0f);entityData.define(QZ,0f);}
    private void syncPose(){
        if(body==null)return;double[] q=body.quaternion();
        entityData.set(QW,(float)q[0]);entityData.set(QX,(float)q[1]);entityData.set(QY,(float)q[2]);entityData.set(QZ,(float)q[3]);
    }
    @Override public void onAddedToWorld(){
        super.onAddedToWorld();
        if(!level().isClientSide && !TurretDebrisBudget.admit(level(),getUUID()))discard();
    }
    @Override public void onRemovedFromWorld(){
        if(!level().isClientSide)TurretDebrisBudget.remove(level(),getUUID());
        super.onRemovedFromWorld();
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide){
            smoke(level().getGameTime(),tickCount);
            System.arraycopy(display,0,previous,0,4);
            if(lerpSteps>0){setPos(getX()+(lerpX-getX())/lerpSteps,getY()+(lerpY-getY())/lerpSteps,getZ()+(lerpZ-getZ())/lerpSteps);lerpSteps--;}
            slerp(display,new float[]{entityData.get(QW),entityData.get(QX),entityData.get(QY),entityData.get(QZ)},.6f,display);
            return;
        }
        if(invalid || snapshot==null || body==null || expiresAt<=level().getGameTime() || getY()<level().getMinBuildHeight()-64){discard();return;}
        if(!(level() instanceof ServerLevel server) || !VsPhysics.isLiveLevel(server) || !loaded(server))return;
        body.moveTo(getX(),getY(),getZ());
        if(ground==null)ground=new WheelDebrisGround(level());
        ground.clear();double impact=body.step(ground);
        setPos(body.x(),body.y(),body.z());syncPose();
        if(soundWait>0)soundWait--;
        if(impact>=2 && soundWait==0){
            level().playSound(null,getX(),getY(),getZ(),SoundEvents.ANVIL_LAND,SoundSource.BLOCKS,.8f,.65f);soundWait=10;
        }
    }
    private boolean loaded(ServerLevel level){
        double radius=snapshot.radius()+1;
        int x0=((int)Math.floor(getX()-radius))>>4,x1=((int)Math.floor(getX()+radius))>>4;
        int z0=((int)Math.floor(getZ()-radius))>>4,z1=((int)Math.floor(getZ()+radius))>>4;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)if(level.getChunkSource().getChunkNow(x,z)==null)return false;
        return true;
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){
        lerpX=x;lerpY=y;lerpZ=z;lerpSteps=teleport?1:Math.max(1,Math.min(steps,5));
    }
    public float[] renderQuaternion(float partial){float[] result=new float[4];slerp(previous,display,partial,result);return result;}
    private static void slerp(float[] a,float[] b,float t,float[] out){
        double dot=a[0]*b[0]+a[1]*b[1]+a[2]*b[2]+a[3]*b[3],sign=dot<0?-1:1;
        dot=Math.min(1,Math.abs(dot));t=Math.max(0,Math.min(1,t));
        double wa=1-t,wb=t*sign;
        if(dot<.9995){double angle=Math.acos(dot),sin=Math.sin(angle);wa=Math.sin((1-t)*angle)/sin;wb=Math.sin(t*angle)/sin*sign;}
        double w=wa*a[0]+wb*b[0],x=wa*a[1]+wb*b[1],y=wa*a[2]+wb*b[2],z=wa*a[3]+wb*b[3];
        double norm=Math.sqrt(w*w+x*x+y*y+z*z);if(norm<1e-9 || !Double.isFinite(norm))return;
        out[0]=(float)(w/norm);out[1]=(float)(x/norm);out[2]=(float)(y/norm);out[3]=(float)(z/norm);
    }
    @Override public boolean isPickable(){return false;}
    @Override public boolean isPushable(){return false;}
    @Override public boolean isAttackable(){return false;}
    @Override public boolean isPushedByFluid(){return false;}
    @Override public boolean canChangeDimensions(){return false;}
    @Override protected boolean canAddPassenger(Entity passenger){return false;}
    @Override public boolean shouldBeSaved(){return !invalid && snapshot!=null;}
    @Override public boolean shouldRenderAtSqrDistance(double distance){return distance<256*256;}
    @Override public AABB getBoundingBoxForCulling(){return new AABB(position(),position()).inflate(snapshot==null?1:snapshot.radius()+.5);}

    @Override protected void addAdditionalSaveData(CompoundTag tag){
        if(snapshot==null || body==null)return;
        tag.put("Snapshot",visualSnapshot());tag.putLong("ExpiresAt",expiresAt);tag.putLong("SourceShip",sourceShip);
        if(sourceGun!=null)tag.putUUID("SourceGun",sourceGun);
        ListTag data=new ListTag();for(double value:body.save())data.add(DoubleTag.valueOf(value));tag.put("Body",data);
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag){
        try{
            snapshot=TurretDebrisSnapshot.read(tag.getCompound("Snapshot"));
            smokeUntil=tag.getCompound("Snapshot").getLong("HullSmokeUntil");
            ListTag data=tag.getList("Body",Tag.TAG_DOUBLE);
            if(data.size()!=TurretDebrisBody.SAVE_SIZE)throw new IllegalArgumentException("turret body length");
            double[] state=new double[data.size()];for(int i=0;i<state.length;i++)state[i]=data.getDouble(i);
            body=new TurretDebrisBody(snapshot.points());if(!body.load(state))throw new IllegalArgumentException("turret body state");
            sourceShip=tag.getLong("SourceShip");sourceGun=tag.hasUUID("SourceGun")?tag.getUUID("SourceGun"):null;
            expiresAt=Math.min(tag.getLong("ExpiresAt"),level().getGameTime()+LIFETIME);
            syncPose();invalid=false;
        }catch(RuntimeException failure){invalid=true;snapshot=null;body=null;}
    }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override public void writeSpawnData(FriendlyByteBuf buffer){
        buffer.writeNbt(snapshot==null?new CompoundTag():visualSnapshot());
        buffer.writeFloat(entityData.get(QW));buffer.writeFloat(entityData.get(QX));buffer.writeFloat(entityData.get(QY));buffer.writeFloat(entityData.get(QZ));
    }
    @Override public void readSpawnData(FriendlyByteBuf buffer){
        try{
            CompoundTag data=buffer.readNbt();
            snapshot=TurretDebrisSnapshot.read(data);
            smokeUntil=data.getLong("HullSmokeUntil");
            for(int i=0;i<4;i++){float value=buffer.readFloat();if(!Float.isFinite(value))throw new IllegalArgumentException("turret spawn rotation");display[i]=previous[i]=value;}
            entityData.set(QW,display[0]);entityData.set(QX,display[1]);entityData.set(QY,display[2]);entityData.set(QZ,display[3]);
        }catch(RuntimeException failure){invalid=true;snapshot=null;}
    }
}
