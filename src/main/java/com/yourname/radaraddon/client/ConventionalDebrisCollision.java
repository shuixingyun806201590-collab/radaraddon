package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Swept voxel contacts, without chunk loads or Level.clip's VS redirects. No gameplay forces. */
public final class ConventionalDebrisCollision {
    private ConventionalDebrisCollision() {}
    public static ConventionalDebrisHit trace(Level level, Vec3 from, Vec3 to) {
        if(!VsPhysics.isLiveLevel(level))return null;
        BlockHitResult hit=blocks(level,from,to);
        ConventionalDebrisHit best=hit==null?null:new ConventionalDebrisHit(hit.getLocation(),
                Vec3.atLowerCornerOf(hit.getDirection().getNormal()),level.getBlockState(hit.getBlockPos()),hit.getBlockPos(),0);
        Vec3 limit=best==null?to:best.point();
        for(Object ship:VsPhysics.rayShips(level,from,limit)) {
            Vec3 a=VsPhysics.pointToLocal(ship,from,false),b=VsPhysics.pointToLocal(ship,limit,false);
            if(a==null||b==null)continue;
            Level yard=VsPhysics.shipLevel(level,ship);
            BlockHitResult h=blocks(yard,a,b);if(h==null)continue;
            Vec3 p=VsPhysics.pointToWorld(ship,h.getLocation(),false);
            Vec3 normal=VsPhysics.directionToWorld(ship,Vec3.atLowerCornerOf(h.getDirection().getNormal()),false);
            if(p==null||normal==null)continue;
            if(best==null||p.distanceToSqr(from)<best.point().distanceToSqr(from)) {
                best=new ConventionalDebrisHit(p,normal.normalize(),yard.getBlockState(h.getBlockPos()),
                        h.getBlockPos(),VsPhysics.shipId(ship));limit=p;
            }
        }
        return best;
    }
    private static BlockHitResult blocks(Level level,Vec3 from,Vec3 to) {
        if(from.distanceToSqr(to)<1e-12)return null;
        return BlockGetter.traverseBlocks(from,to,Boolean.TRUE,(ctx,pos)->{
            if(!level.hasChunkAt(pos))return null;
            var state=level.getBlockState(pos);
            if(state.isAir())return null;
            var shape=state.getCollisionShape(level,pos,CollisionContext.empty());
            return shape.isEmpty()?null:shape.clip(from,to,pos);
        },ctx->null);
    }
}
