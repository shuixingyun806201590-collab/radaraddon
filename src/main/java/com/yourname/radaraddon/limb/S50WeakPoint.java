package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/** An attack is anchored to one real voxel and a ship-local face. Never aim through an AABB. */
record S50WeakPoint(Vec3 surface,Direction inward) {
    private static BlockPos scan(ServerLevel level,Object ship,AABB box,Vec3 near) {
        int cx=(int)Math.floor(near.x)>>4, cz=(int)Math.floor(near.z)>>4;
        int best=5, checked=0;
        double distance=Double.POSITIVE_INFINITY;
        BlockPos choice=null;
        long id=VsPhysics.shipId(ship);
        // Loaded block entities cover magazines, guns and controllers even deep inside a hull.
        // Visit near columns first. A capital ship cannot monopolise the server tick.
        outer: for (int ring=0;ring<=2;ring++) for (int x=-ring;x<=ring;x++) for (int z=-ring;z<=ring;z++) {
            if (Math.max(Math.abs(x),Math.abs(z))!=ring) continue;
            var chunk=level.getChunkSource().getChunkNow(cx+x,cz+z);
            if (chunk==null) continue;
            for (var be:chunk.getBlockEntities().values()) {
                if (++checked>512) break outer;
                BlockPos p=be.getBlockPos();
                Vec3 c=Vec3.atCenterOf(p);
                if (be.isRemoved() || !box.contains(c)) continue;
                var key=ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
                if (key==null) continue;
                int priority=StalkerSensorRules.weakPoint(key.getPath());
                double d=c.distanceToSqr(near);
                if (priority>=5 || priority>best || priority==best && d>=distance || VsPhysics.shipId(VsPhysics.shipAt(level,p))!=id) continue;
                best=priority;
                distance=d;
                choice=p.immutable();
            }
        }
        if (best<=2) return choice;
        // Seats and running gear need not have block entities.
        BlockPos center=BlockPos.containing(near);
        for (BlockPos p:BlockPos.betweenClosed(center.offset(-5,-3,-5),center.offset(5,3,5))) {
            Vec3 c=Vec3.atCenterOf(p);
            if (!box.contains(c)) continue;
            var chunk=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
            if (chunk==null) continue;
            var state=chunk.getBlockState(p);
            if (state.isAir()) continue;
            var key=ForgeRegistries.BLOCKS.getKey(state.getBlock());
            if (key==null) continue;
            int priority=StalkerSensorRules.weakPoint(key.getPath());
            double d=c.distanceToSqr(near);
            if (priority>=5 || priority>best || priority==best && d>=distance || VsPhysics.shipId(VsPhysics.shipAt(level,p))!=id) continue;
            best=priority;
            distance=d;
            choice=p.immutable();
        }
        return choice;
    }

    static S50WeakPoint find(ServerLevel level,StalkerPerception sensor,Object ship,Vec3 from,Vec3 skin,int tactic) {
        AABB box=VsPhysics.localBounds(ship);
        Vec3 local=VsPhysics.pointToLocal(ship,skin,false), eye=VsPhysics.pointToLocal(ship,from,false);
        if (box==null || local==null || eye==null) return null;
        box=box.inflate(1);
        Vec3 mid=box.getCenter();
        if (tactic==StalkerSensorRules.HEAVY) {
            BlockPos weak=scan(level,ship,box,local);
            Vec3 goal=weak==null ? local : Vec3.atCenterOf(weak);
            // Strike down through the roof or squarely into the facing plate. The ray ends at
            // the selected module, so subsequent inward damage stays in its column.
            Vec3 toward=goal.subtract(eye);
            Direction face=Direction.getNearest(toward.x,toward.y,toward.z);
            for (int attempt=0;attempt<2;attempt++) {
                Direction d=attempt==0 ? Direction.DOWN : face;
                Vec3 normal=Vec3.atLowerCornerOf(d.getNormal());
                Vec3 a=VsPhysics.pointToWorld(ship,goal.subtract(normal.scale(13)),false);
                Vec3 b=VsPhysics.pointToWorld(ship,goal.add(normal.scale(.4)),false);
                if (a==null || b==null || a.distanceToSqr(from)>64*64 || !sensor.clearTo(level,from,a,0)) continue;
                var hit=sensor.trace(level,a,b);
                if (hit!=null && hit.shipId()==VsPhysics.shipId(ship) && hit.blockPos()!=null)
                    return new S50WeakPoint(Vec3.atCenterOf(hit.blockPos()).subtract(normal.scale(.50)),d);
            }
        } else if (tactic==StalkerSensorRules.MEDIUM) {
            boolean longX=box.getXsize()>=box.getZsize();
            double x=longX ? mid.x : eye.x>mid.x ? box.maxX-1.6 : box.minX+1.6;
            double z=!longX ? mid.z : eye.z>mid.z ? box.maxZ-1.6 : box.minZ+1.6;
            Vec3 rim=VsPhysics.pointToWorld(ship,new Vec3(x,mid.y+.16*box.getYsize(),z),false);
            if (rim!=null && rim.distanceToSqr(from)<64*64) {
                S50WeakPoint edge=contact(sensor.trace(level,from,rim),ship,eye);
                if (edge!=null) return edge;
            }
        }
        return contact(sensor.trace(level,from,skin.add(skin.subtract(from).normalize().scale(1.2))),ship,eye);
    }

    private static S50WeakPoint contact(WorldShipRayHit hit,Object ship,Vec3 eye) {
        if (hit==null || hit.blockPos()==null || hit.shipId()!=VsPhysics.shipId(ship)) return null;
        Vec3 p=VsPhysics.pointToLocal(ship,hit.location(),false);
        if (p==null) return null;
        Vec3 delta=Vec3.atCenterOf(hit.blockPos()).subtract(p);
        if (delta.lengthSqr()<.01) delta=p.subtract(eye);
        return new S50WeakPoint(p,Direction.getNearest(delta.x,delta.y,delta.z));
    }
}
