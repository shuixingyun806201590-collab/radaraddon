package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.rappel.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import com.yourname.radaraddon.crane.CraneRopeSeg;
import com.yourname.radaraddon.crew.CrewSeats;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** The two ship-local anchors on the open side of the passenger blueprint. */
final class CabinRopes {
    private CabinRopes(){}
    static BlockPos anchor(BlockPos origin,int lane){return origin.offset(4,2,lane==0?-2:-5);}
    static void deploy(ServerLevel l,Object ship,BlockPos origin,boolean down){
        if(origin==null || !(VsPhysics.shipLevel(l,ship) instanceof ServerLevel yard))return;
        for(int lane=0;lane<2;lane++){
            BlockPos p=anchor(origin,lane);
            var state=LoadedBlocks.state(yard,p);
            if(state==null || !(state.getBlock() instanceof RappelAnchorBlock) ||
                VsPhysics.shipId(VsPhysics.shipAt(yard,p))!=VsPhysics.shipId(ship))continue;
            if(!down && state.getValue(RappelAnchorBlock.POWERED))continue;
            if(state.getValue(RappelAnchorBlock.DEPLOYED)!=down)
                yard.setBlock(p,state.setValue(RappelAnchorBlock.DEPLOYED,down),3);
        }
    }
    static CraneRopeSeg line(ServerLevel l,Object ship,BlockPos p){
        if(!(VsPhysics.shipLevel(l,ship) instanceof ServerLevel yard) || !LoadedBlocks.loaded(yard,p)
            || !(yard.getBlockEntity(p) instanceof RappelAnchorBlockEntity be))return null;
        return be.seg();
    }
    static boolean descending(ServerLevel l,Object ship,BlockPos origin,net.minecraft.server.level.ServerPlayer player){
        if(player.isSpectator() || !player.isAlive() || player.onGround())return false;
        Vec3 p=player.position();
        for(int lane=0;lane<2;lane++){
            var rope=line(l,ship,anchor(origin,lane));
            if(rope!=null && p.y>=rope.bottom.y-.5 && p.y<=rope.top.y &&
                Math.hypot(p.x-rope.top.x,p.z-rope.top.z)<2)return true;
        }
        return false;
    }
    static void reconcile(ServerLevel l,Object ship,long id,java.util.Map<java.util.UUID,DeckSeat> riders){
        Vec3 here=VsPhysics.worldPos(ship);
        if(here==null)return;
        var area=new net.minecraft.world.phys.AABB(here,here).inflate(22,55,22);
        for(DeckSeat seat:l.getEntitiesOfClass(DeckSeat.class,area,s->s.inAircraft(id))){
            var passenger=seat.getFirstPassenger();
            if(passenger instanceof LivingEntity && passenger.isAlive())riders.put(passenger.getUUID(),seat);
        }
    }

    // A road slab, stair or path may have a walkable top without a full, sturdy UP face.
    // Trust only a loaded collision surface directly beneath the rope endpoint.
    static Vec3 floor(ServerLevel l,Vec3 bottom){
        BlockPos pos=BlockPos.containing(bottom.x,bottom.y-.01,bottom.z);
        if(!l.getWorldBorder().isWithinBounds(pos))return null;
        var block=LoadedBlocks.state(l,pos);
        if(block==null || !block.getFluidState().isEmpty())return null;
        for(var box:block.getCollisionShape(l,pos).toAabbs()){
            double x=bottom.x-pos.getX(),z=bottom.z-pos.getZ(),y=pos.getY()+box.maxY;
            if(x>=box.minX && x<=box.maxX && z>=box.minZ && z<=box.maxZ && Math.abs(y-bottom.y)<.15)
                return new Vec3(bottom.x,y,bottom.z);
        }
        return null;
    }
    static Vec3 stepSurface(ServerLevel l,Vec3 door){
        BlockPos base=BlockPos.containing(door);
        for(int i=0;i<=5;i++){
            BlockPos pos=base.below(i);
            var block=LoadedBlocks.state(l,pos);
            if(block==null || !block.getFluidState().isEmpty())return null;
            var shape=block.getCollisionShape(l,pos);
            if(!shape.isEmpty())return floor(l,new Vec3(door.x,pos.getY()+shape.max(net.minecraft.core.Direction.Axis.Y),door.z));
        }
        return null;
    }
    static Vec3 feet(ServerLevel l,CraneRopeSeg line,LivingEntity who){
        if(line==null || line.top.y-line.bottom.y<3)return null;
        Vec3 b=line.bottom,at=CrewSeats.stand(l,b.x,b.y,b.z);
        if(at==null || Math.abs(at.y-b.y)>1.2)at=floor(l,b);
        if(at==null || !l.noCollision(who,DeckSpot.space(at)))return null;
        return at;
    }
}
