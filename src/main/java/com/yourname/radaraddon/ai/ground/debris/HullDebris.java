package com.yourname.radaraddon.ai.ground.debris;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.director.NativeBreaks;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Bounded, read-only copy of an already retired AI hull. Never loads chunks or edits yard blocks. */
public final class HullDebris {
    private HullDebris(){}
    public static ThrownTurretEntity create(ServerLevel level,Object ship,long id){
        if(ThrownTurretContent.TURRET==null || VsPhysics.loadedShipById(level,id)!=ship)return null;
        ThrownTurretEntity entity=null;
        try{
            var bounds=VsPhysics.localBounds(ship);
            if(bounds==null || !(VsPhysics.shipLevel(level,ship) instanceof ServerLevel yard))return null;
            BlockPos low=BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ);
            BlockPos high=BlockPos.containing(bounds.maxX,bounds.maxY,bounds.maxZ);
            int sx=high.getX()-low.getX()+1,sy=high.getY()-low.getY()+1,sz=high.getZ()-low.getZ()+1;
            if(sx<1||sy<1||sz<1||sx>64||sy>64||sz>64||sx*sy*sz>8192)return null;
            Vec3 base=Vec3.atLowerCornerOf(low);
            Vec3 origin=VsPhysics.pointToWorld(ship,base,false);
            Vec3 x=VsPhysics.pointToWorld(ship,base.add(1,0,0),false).subtract(origin);
            Vec3 y=VsPhysics.pointToWorld(ship,base.add(0,1,0),false).subtract(origin);
            Vec3 z=VsPhysics.pointToWorld(ship,base.add(0,0,1),false).subtract(origin);
            List<TurretDebrisCell> cells=new ArrayList<>();
            Vec3 sum=Vec3.ZERO;
            for(int cx=low.getX()>>4;cx<=high.getX()>>4;cx++)for(int cz=low.getZ()>>4;cz<=high.getZ()>>4;cz++){
                BlockPos sample=new BlockPos(cx<<4,low.getY(),cz<<4);
                if(VsPhysics.shipId(VsPhysics.shipAt(yard,sample))!=id)continue;
                var chunk=yard.getChunkSource().getChunkNow(cx,cz);
                if(chunk==null)return null;
                for(BlockPos pos:BlockPos.betweenClosed(Math.max(cx<<4,low.getX()),low.getY(),Math.max(cz<<4,low.getZ()),
                        Math.min((cx<<4)+15,high.getX()),high.getY(),Math.min((cz<<4)+15,high.getZ()))){
                    var state=chunk.getBlockState(pos);
                    if(state.isAir()||state.liquid())continue;
                    if(cells.size()>=TurretDebrisSnapshot.MAX_BLOCKS)return null;
                    BlockPos local=pos.subtract(low);
                    var be=state.hasBlockEntity()?ExistingBlockEntities.get(yard,pos):null;
                    cells.add(new TurretDebrisCell(local,state,be==null?null:be.saveWithFullMetadata()));
                    sum=sum.add(Vec3.atCenterOf(local));
                }
            }
            if(cells.isEmpty())return null;
            DebrisSkins.report(id,"hull",cells);
            var part=new TurretDebrisPart(origin,x,y,z,cells);
            Vec3 center=part.point(sum.scale(1.0/cells.size()));
            if(!TurretDebrisSnapshot.finite(center)||!level.getWorldBorder().isWithinBounds(BlockPos.containing(center)))return null;
            var snapshot=TurretDebrisSnapshot.tryCapture(List.of(part.relativeTo(center)));
            if(snapshot==null)return null;
            entity=new ThrownTurretEntity(ThrownTurretContent.TURRET,level);
            entity.initialize(snapshot,center,Vec3.ZERO,Vec3.ZERO,id,null);
            entity.startSmoke();
            if(level.addFreshEntity(entity)&&!entity.isRemoved()){
                if(NativeBreaks.accepting(level))
                    NativeBreaks.note(level,"NATIVE_FX_CUE",id,center.x,center.y,center.z,"hull_smoke",entity.getUUID());
                LogUtils.getLogger().info("[debris] hull {} copied {} cells at {}",id,cells.size(),center);
                return entity;
            }
        }catch(RuntimeException error){
            LogUtils.getLogger().warn("[debris] hull {} snapshot failed",id,error);
        }
        if(entity!=null&&!entity.isRemoved())entity.discard();
        return null;
    }
}
