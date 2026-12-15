package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.bread.block.SeatblockBlock;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import java.util.*;

final class Airframe {
    final List<FlightPart> parts=new ArrayList<>();
    final BlockPos seat;
    final long id;
    final boolean legacy;
    final RotorRig rig;
    final CompoundTag cfg;
    final Vec3 centre;
    Direction heading;
    Vec3 forward;
    boolean uncertain,hasPropeller,dirty=true;
    int engines,surfaces,live;
    double span,aid;
    final Direction detected;

    static boolean isSeat(ServerLevel l,BlockPos pos,long id) {
        return l.hasChunkAt(pos) && l.getBlockState(pos).getBlock() instanceof SeatblockBlock
            && VsPhysics.shipId(VsPhysics.shipAt(l,pos))==id;
    }
    Airframe(ServerPlayer p,Object ship,BlockPos pos,boolean legacy) throws Exception {
        this(p,ship,pos,legacy,null);
    }
    Airframe(ServerPlayer p,Object ship,BlockPos pos,boolean legacy,RotorRig rig) throws Exception {
        this.rig=rig;
        seat=pos; this.legacy=legacy;
        id=VsPhysics.shipId(ship);
        var l=p.serverLevel();
        cfg=CraftProfiles.get(l).read(id);
        var bounds=VsPhysics.localBounds(ship);
        var centreOfMass=VsPhysics.centerOfMassInShip(ship);
        centre=centreOfMass!=null?centreOfMass:bounds!=null?bounds.getCenter():Vec3.atCenterOf(pos);
        Direction seated=isSeat(l,pos,id)?l.getBlockState(pos).getValue(SeatblockBlock.FACING):Direction.SOUTH;
        if(rig!=null){
            detected=seated;
            configure();
            return;
        }
        Vec3 jets=Vec3.ZERO;
        boolean lua=false;
        for(long key:VsPhysics.activeChunks(ship)){
            var chunk=l.getChunkSource().getChunkNow(ChunkPos.getX(key),ChunkPos.getZ(key));
            if(chunk==null)continue;
            for(var b:chunk.getBlockEntities().values()){
                if(b.isRemoved() || !b.getClass().getName().startsWith("com.verr1.controlcraft.") ||
                    VsPhysics.shipId(VsPhysics.shipAt(l,b.getBlockPos()))!=id)continue;
                if(b.getClass().getName().equals(CraftController.LUA))lua=true;
                int kind=switch(b.getClass().getSimpleName()){
                    case "JetBlockEntity"->0;
                    case "PropellerControllerBlockEntity"->1;
                    case "CompactFlapBlockEntity"->2;
                    case "FlapBearingBlockEntity"->3;
                    default->-1;
                };
                if(kind<0)continue;
                if(parts.size()>=256)throw new IllegalStateException("飞行部件超过 256 个");
                var part=new FlightPart(b,kind,legacy);
                parts.add(part);
                if(kind==0)jets=jets.add(part.axis);
            }
        }
        parts.sort(Comparator.comparingLong(a->a.be.getBlockPos().asLong()));
        boolean jet=Math.hypot(jets.x,jets.z)>.6;
        detected=legacy?Direction.SOUTH:jet?Direction.getNearest(jets.x,0,jets.z):seated;
        uncertain=!legacy && (lua || !jet || detected!=seated);
        configure();
        // A stale heading from a previous layout must not lock the pilot out of settings.
        if(!usable() && cfg.contains("nose")){
            cfg.remove("nose");
            configure();
            uncertain=true;
        }
    }
    void configure(){
        heading=cfg.contains("nose")&&!legacy?Direction.from2DDataValue(cfg.getInt("nose")):detected;
        forward=Vec3.atLowerCornerOf(heading.getNormal());
        engines=surfaces=0;span=0;hasPropeller=rig!=null;
        for(var part:parts){
            part.calibrate(centre,forward,cfg);
            if(part.engine()){
                if(part.aligned(forward)){
                    engines++;
                    if(part.kind==1 && !legacy)hasPropeller=true;
                }
            }else{
                Vec3 r=Vec3.atCenterOf(part.be.getBlockPos()).subtract(centre);
                span=Math.max(span,Math.abs(r.x*forward.z-r.z*forward.x));
                if(Math.abs(part.axis.y)<.6)surfaces++;
            }
        }
        aid=cfg.contains("aid")?FlightLaw.clamp(cfg.getInt("aid")*.25,0,1):.75;
        if(rig!=null)engines=rig.mains;
        dirty=true;
    }
    boolean usable(){return rig!=null || legacy || engines>0 && surfaces>=2 && span>=.5;}
    Quaterniond orientation(Object ship){
        var r=VsPhysics.testFlightRotation(ship);
        if(r==null)throw new IllegalStateException("飞机姿态不可用");
        return new Quaterniond(r).rotateY(Math.atan2(forward.x,forward.z));
    }
    boolean refresh(ServerLevel l) {
        if(rig!=null)return rig.refresh(this,l);
        int online=0;
        for(var part:parts){
            if(part.be.isRemoved() || !l.hasChunkAt(part.be.getBlockPos()) ||
                    VsPhysics.shipId(VsPhysics.shipAt(l,part.be.getBlockPos()))!=id)
                return false;
            if(part.engine() && part.aligned(forward) && part.available())online++;
        }
        if(online!=live)dirty=true;
        live=online;
        return true;
    }
    void release(){
        if(rig!=null)rig.release();
        if(!legacy)for(var part:parts)try{part.clear();}
        catch(ReflectiveOperationException e){com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Flight port release",e);}
    }
    CompoundTag layout(Object ship){
        CompoundTag info=new CompoundTag();
        info.putBoolean("legacy",legacy);
        info.putBoolean("uncertain",uncertain);
        info.putBoolean("primary",cfg.contains("main"));
        info.putDouble("mass",VsPhysics.mass(ship));
        info.putInt("engines",engines);
        info.putInt("surfaces",surfaces);
        info.putInt("aid",(int)(aid*4));
        info.putInt("step",step());
        info.putInt("level",cfg.contains("level")?cfg.getInt("level"):2);
        info.putInt("sense",cfg.contains("sense")?cfg.getInt("sense"):2);
        int[] data=new int[parts.size()*6];int i=0;
        for(var part:parts) {
            var pos=part.be.getBlockPos().subtract(seat);
            data[i++]=pos.getX();data[i++]=pos.getY();data[i++]=pos.getZ();
            data[i++]=part.kind;data[i++]=part.role;
            data[i++]=(part.reverse?1:0)|(part.available()?2:0)|(part.horizontal.lengthSqr()>.1?4:0);
        }
        info.putIntArray("parts",rig==null?data:rig.layout(seat));
        info.putBoolean("rotary",rig!=null);
        info.putBoolean("propeller",hasPropeller);
        dirty=false;
        return info;
    }
    int step(){return cfg.contains("step")?cfg.getInt("step"):5;}
}
