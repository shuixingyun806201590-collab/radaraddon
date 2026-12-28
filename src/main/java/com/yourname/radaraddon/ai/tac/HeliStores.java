package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static com.yourname.radaraddon.ai.tac.HeliPlanner.*;

/** Owned by one pilot. No loaded chunk requests, no periodic hull-wide rescans. */
final class HeliStores {
    final ArrayList<HeliRack> racks=new ArrayList<>();
    int gun=300, cursor, missing;
    ServerLevel yard;
    boolean initialized;
    double mass;
    final Map<String,Integer> destroyed=new HashMap<>();
    private void lost(HeliRack r){
        if(r.capacity>0)destroyed.merge(r.item(),r.capacity,Integer::sum);
        missing++;
    }
    boolean damaged(Object ship){
        return ship==null || missing>0 || (mass>0 && VsPhysics.mass(ship)<mass*.94) ||
                com.yourname.radaraddon.munitions.AiCombatMass.hasDebit(VsPhysics.shipId(ship));
    }

    void scan(ServerLevel level,Object ship,long sid,int variant) {
        var box=VS2ReflectionHelper.getShipyardAABB(ship);
        if(box==null || box.getXsize()*box.getYsize()*box.getZsize()>65536)return;
        yard=VS2ReflectionHelper.resolveShipyardLevel(ship,level);
        if(yard==null)yard=level;
        var min=BlockPos.containing(box.minX,box.minY,box.minZ);
        var max=BlockPos.containing(box.maxX,box.maxY,box.maxZ);
        for(int x=min.getX()>>4;x<=max.getX()>>4;x++)for(int z=min.getZ()>>4;z<=max.getZ()>>4;z++)
            if(yard.getChunkSource().getChunkNow(x,z)==null)return;
        for(var pos:BlockPos.betweenClosed(min,max)){
            var state=yard.getBlockState(pos);
            boolean slot=state.is(RadarAddonMod.HELI_SLOT.get());
            // Previously cached copies of the bundled blueprint still contain two legacy racks.
            if(!slot && !state.is(com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK.get()))continue;
            if(VsPhysics.shipId(VsPhysics.shipAt(yard,pos))!=sid)continue;
            var dir=slot?state.getValue(HeliHardpointBlock.FORWARD):state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if(dir.getAxis().isVertical())continue;
            int type=slot?switch(state.getValue(HeliHardpointBlock.SLOT)){
                case PRIMARY -> variant;
                case SECONDARY -> KIND_RK;
                case WINGTIP -> KIND_AA;
            }:variant;
            var right=dir.getClockWise();
            int side=(pos.getX()+.5-box.getCenter().x)*right.getStepX()+(pos.getZ()+.5-box.getCenter().z)*right.getStepZ()<0?-1:1;
            var rack=new HeliRack(pos,type,dir,side);
            if(rack.show(yard,rack.capacity))racks.add(rack);
            if(racks.size()>=32)break;
        }
        mass=VsPhysics.mass(ship);
        initialized=true;
    }

    void verify(long sid) {
        for(int i=racks.size()-1;i>=0;i--){
            var r=racks.get(i);
            if(yard.getChunkSource().getChunkNow(r.pos.getX()>>4,r.pos.getZ()>>4)!=null && !r.intact(yard,sid)){
                racks.remove(i);lost(r);
            }
        }
    }
    int rounds(int type){
        int n=0;
        for(int i=0;i<racks.size();i++)if(racks.get(i).type==type)n+=racks.get(i).left;
        return n;
    }
    int loaded(int type){
        int n=0;
        for(int i=0;i<racks.size();i++)if(racks.get(i).type==type && racks.get(i).left>0)n++;
        return n;
    }
    HeliRack next(int type,int side,long sid){
        HeliRack fallback=null;
        for(int i=0;i<racks.size();i++){
            var r=racks.get((i+cursor)%racks.size());
            if(r.type!=type || r.left<=0 || !r.intact(yard,sid))continue;
            if(side==0 || r.side==side)return r;
            fallback=r;
        }
        return fallback;
    }
    void consume(HeliRack r){
        cursor=racks.indexOf(r)+1;
        if(!r.show(yard,r.left-1)){
            racks.remove(r);lost(r);
            RadarAddonMod.LOGGER.warn("Helicopter rack unavailable after launch at {}",r.pos);
        }
    }
    Map<String,Integer> cost(){
        Map<String,Integer> need=new HashMap<>(destroyed);
        if(gun<300)need.put("createbigcannons:autocannon_cartridge",300-gun);
        for(var r:racks)if(r.capacity>r.left)need.merge(r.item(),r.capacity-r.left,Integer::sum);
        return Map.copyOf(need);
    }
    void reload(long sid){
        verify(sid);
        for(var r:racks)r.show(yard,r.capacity);
        gun=300;
    }
}
