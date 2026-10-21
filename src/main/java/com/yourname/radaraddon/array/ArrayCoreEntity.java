package com.yourname.radaraddon.array;

import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Fixed faces reuse the existing console's TWS/SCR/STT pipeline, with no mechanical scan animation. */
public final class ArrayCoreEntity extends AesaArrayBlockEntity implements ArrayPart, com.yourname.radaraddon.thermal.ThermalEmitter {
    private ArrayPose pose=ArrayPose.DEFAULT;
    private boolean deployed=true;
    private float progress=1, previous=1;
    private float headYaw, previousHeadYaw, headPitch=15, previousHeadPitch=15;
    private int settleTicks;
    public ArrayCoreEntity(BlockPos p,BlockState s){super(ArrayContent.CORE_ENTITY,p,s);}
    /** Thermal (10-21): the array is drawn by its BER only; transmitters and the generator read warm in FLIR. */
    @Override public int thermalHeat(){return 176;}
    @Override public void onLoad(){super.onLoad();com.yourname.radaraddon.thermal.ThermalEmitters.loaded(this);}
    @Override public void setRemoved(){com.yourname.radaraddon.thermal.ThermalEmitters.removed(this);super.setRemoved();}
    @Override public void onChunkUnloaded(){com.yourname.radaraddon.thermal.ThermalEmitters.removed(this);super.onChunkUnloaded();}
    public boolean patriot(){return getBlockState().is(ArrayContent.PATRIOT);}
    public ArrayPose pose(){return pose;}
    public boolean deployed(){return deployed;}
    @Override public void setCallsign(String raw){super.setCallsign(raw);setChanged();}
    // Callsign and electronic steering ride the fixed-size array message, never the vanilla BE packet.
    @Override protected boolean syncDedicated(){ArrayNetwork.changed(this);return true;}
    public float progress(float partial){return previous+(progress-previous)*partial;}
    public float headLift(float partial){return patriot()?ArrayGeometry.lift(progress(partial)):0;}
    public float headYaw(float partial){return net.minecraft.util.Mth.rotLerp(partial,previousHeadYaw,headYaw);}
    public float headPitch(float partial){return previousHeadPitch+(headPitch-previousHeadPitch)*partial;}
    @Override public boolean isAntennaAvailable(){return deployed && settleTicks==0;}
    public void configure(ArrayPose p,boolean enabled){
        if(!p.valid())return;
        pose=p;
        if(deployed!=enabled){deployed=enabled;settleTicks=patriot()?40:0;}
        setChanged();
        if(level!=null&&!level.isClientSide&&!isAntennaAvailable())AntennaIndex.remove(level,worldPosition);
        ArrayNetwork.changed(this);
    }
    public static void tick(Level l,BlockPos p,BlockState s,ArrayCoreEntity be){
        if(!VsPhysics.isLiveLevel(l))return;
        be.previous=be.progress;be.progress=Math.max(0,Math.min(1,be.progress+(be.deployed?.025f:-.025f)));
        be.previousHeadYaw=be.headYaw;be.previousHeadPitch=be.headPitch;
        be.headYaw=net.minecraft.util.Mth.approachDegrees(be.headYaw,be.deployed?be.pose.headYaw():0,6);
        be.headPitch=net.minecraft.util.Mth.approach(be.headPitch,be.deployed||be.progress>.4f?be.pose.headPitch():90,6);
        if(be.settleTicks>0)be.settleTicks--;
        if(l.isClientSide)return;
        if(com.yourname.radaraddon.campaign.CampaignBases.at(l,p)!=null){AntennaIndex.remove(l,p);return;}
        if(be.isAntennaAvailable())AesaArrayBlockEntity.tick(l,p,s,be);
        else AntennaIndex.remove(l,p);
    }
    @Override public Vec3 boresightWorld(){
        double[] n=ArrayGeometry.normal(pose,patriot(),headYaw,headPitch);
        Vec3 local=new Vec3(n[0],n[1],n[2]);
        if(!VsPhysics.isLiveLevel(level))return local;
        Object ship=VsPhysics.shipAt(level,worldPosition);
        Vec3 world=ship==null?local:VsPhysics.directionToWorld(ship,local,false);
        return world!=null&&world.lengthSqr()>1e-8?world.normalize():local;
    }
    @Override public Vec3 worldCenter(){
        double[] c=ArrayGeometry.center(pose,patriot(),headYaw,headPitch,headLift(1));
        Vec3 local=Vec3.atCenterOf(worldPosition).add(c[0],c[1],c[2]);
        if(!VsPhysics.isLiveLevel(level))return local;
        Object ship=VsPhysics.shipAt(level,worldPosition);
        Vec3 world=ship==null?local:VsPhysics.pointToWorld(ship,local,false);
        return world==null?local:world;
    }
    @Override public AABB getRenderBoundingBox(){return new AABB(worldPosition).inflate(patriot()?17:4);}
    @Override protected void saveAdditional(CompoundTag t){super.saveAdditional(t);ArrayData.save(t,pose,deployed);}
    @Override public void load(CompoundTag t){super.load(t);pose=ArrayData.load(t);deployed=ArrayData.deployed(t);progress=previous=deployed?1:0;settleTicks=0;headYaw=previousHeadYaw=deployed?pose.headYaw():0;headPitch=previousHeadPitch=deployed?pose.headPitch():90;}
    @Override public CompoundTag getUpdateTag(){return saveWithoutMetadata();}
    // Fixed-size dedicated messages synchronize edits even at VS shipyard coordinates.
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket(){return null;}
}
