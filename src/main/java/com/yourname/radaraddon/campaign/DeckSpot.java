package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.*;
import java.util.*;

/** Outward-facing ledge on the rear deck. Local anchors only, never saved world approximations. */
record DeckSpot(BlockPos base,Direction outward) {
    static List<DeckSpot> find(FriendlyTank t,Object ship) {
        AABB b=VsPhysics.localBounds(ship);
        if(b==null || t.corePos==null || !(VsPhysics.shipLevel(t.level,ship) instanceof ServerLevel yard))return List.of();
        var core=LoadedBlocks.state(yard,t.corePos);
        if(core==null || !core.hasProperty(HorizontalDirectionalBlock.FACING))return List.of();
        Direction rear=core.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
        List<DeckSpot> result=new ArrayList<>();
        // Inspect only a small roof neighbourhood. Prefer the very back, then both shoulders.
        for(int back=10;back>=1;back--)for(int side=0;side<=6;side++)for(int sign:new int[]{1,-1}){
            if(side==0 && sign<0)continue;
            Direction flank=sign==1?rear.getClockWise():rear.getCounterClockWise();
            BlockPos col=t.corePos.relative(rear,back).relative(flank,side);
            if(col.getX()+.5<b.minX || col.getX()+.5>b.maxX || col.getZ()+.5<b.minZ || col.getZ()+.5>b.maxZ)continue;
            for(int h=6;h>=0;h--){
                BlockPos p=col.above(h);
                var st=LoadedBlocks.state(yard,p);
                if(st==null)break;
                if(st.getCollisionShape(yard,p).isEmpty())continue;
                for(Direction dir:new Direction[]{rear,flank}){
                    DeckSpot candidate=new DeckSpot(p,dir);
                    if(!candidate.clear(t.level,ship,null))continue;
                    Vec3 at=candidate.top(ship);
                    if(result.stream().noneMatch(slot->slot.top(ship).distanceToSqr(at)<.96)){
                        result.add(candidate);break;
                    }
                }
                break;
            }
        }
        return result;
    }

    Vec3 top(Object ship) {
        return VsPhysics.pointToWorld(ship,Vec3.atBottomCenterOf(base.above()).add(outward.getStepX()*.29,.04,outward.getStepZ()*.29),false);
    }
    Vec3 normal(Object ship){
        Vec3 v=VsPhysics.directionToWorld(ship,Vec3.atLowerCornerOf(outward.getNormal()),false);
        return v==null?Vec3.ZERO:v.multiply(1,0,1).normalize();
    }
    private static boolean open(ServerLevel yard,BlockPos p){
        var st=LoadedBlocks.state(yard,p);
        return st!=null && st.getFluidState().isEmpty() && st.getCollisionShape(yard,p).isEmpty();
    }
    boolean clear(ServerLevel l,Object ship,Entity self){
        if(!(VsPhysics.shipLevel(l,ship) instanceof ServerLevel yard))return false;
        var st=LoadedBlocks.state(yard,base);
        if(st==null || st.getBlock() instanceof CrewSeatBlock || !st.isFaceSturdy(yard,base,Direction.UP)
            || VsPhysics.shipId(VsPhysics.shipAt(yard,base))!=VsPhysics.shipId(ship))return false;
        BlockPos edge=base.relative(outward);
        if(!open(yard,base.above()) || !open(yard,base.above(2)) || !open(yard,edge)
            || !open(yard,edge.above()) || !open(yard,edge.above(2)))return false;
        Vec3 at=top(ship);
        if(!CampaignIntel.inWorld(at) || normal(ship).lengthSqr()<.9)return false;
        AABB box=space(at);
        // The seated legs extend beyond the lip. Reserve room even when two corners face each other.
        if(!l.noCollision(self,space(at.add(normal(ship).scale(.48)))))return false;
        return l.noCollision(self,box) && l.getEntities(self,box.inflate(.13,0,.13),e->e.isAlive() &&
            (e instanceof DeckSeat || e instanceof net.minecraft.world.entity.LivingEntity)).isEmpty();
    }
    static AABB space(Vec3 v){return new AABB(v.x-.34,v.y+.02,v.z-.34,v.x+.34,v.y+1.95,v.z+.34);}
    static Vec3 ground(ServerLevel l,Vec3 from,Vec3 out,Entity self,boolean exit) {
        for(int i=0;i<(exit?16:3);i++){
            double side=i<4?0:((i&1)==0?1:-1)*(1+(i-4)/4);
            Vec3 near=from.add(out.scale(1.35+(i%4)*.6)).add(-side*out.z,0,side*out.x);
            Vec3 at=CrewSeats.stand(l,near.x,from.y-2,near.z);
            if(at==null || at.y>from.y+.5 || at.y<from.y-4.5 || !l.getWorldBorder().isWithinBounds(BlockPos.containing(at)))continue;
            AABB box=space(at);
            AABB climb=new AABB(box.minX,box.minY,box.minZ,box.maxX,Math.max(box.maxY,from.y+2.05),box.maxZ);
            if(l.noCollision(self,climb) && (!exit || l.getEntities(self,box,e->e instanceof net.minecraft.world.entity.LivingEntity).isEmpty()))return at;
        }
        return null;
    }
}
