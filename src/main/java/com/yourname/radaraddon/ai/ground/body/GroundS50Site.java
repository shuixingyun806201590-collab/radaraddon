package com.yourname.radaraddon.ai.ground.body;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** S50's folded standing footprint and its very different, short-lived VMod assembly envelope.
 * The input Y is the top face of the street. All reads are from loaded world chunks. */
public final class GroundS50Site {
    private GroundS50Site() {}

    public static boolean clear(ServerLevel level,Vec3 surface,double heading,boolean checkFeet) {
        int x=(int)Math.floor(surface.x), y=(int)Math.floor(surface.y), z=(int)Math.floor(surface.z);
        if (y<level.getMinBuildHeight()+2 || y+18>=level.getMaxBuildHeight()) return false;
        Direction nose=Direction.fromYRot(heading);
        BlockPos.MutableBlockPos cell=new BlockPos.MutableBlockPos();
        if (checkFeet) {
            for (int end:new int[]{8,-13}) for (int side:new int[]{-8,8}) {
                for (int i=-1;i<=1;i++) for (int j=-1;j<=1;j++) {
                    int px=x+nose.getStepX()*(end+i)-nose.getStepZ()*(side+j);
                    int pz=z+nose.getStepZ()*(end+i)+nose.getStepX()*(side+j);
                    if (level.getChunkSource().getChunkNow(px>>4,pz>>4)==null) return false;
                    boolean solid=false;
                    for (int py=y;py>=y-2;py--) {
                        var state=level.getBlockState(cell.set(px,py,pz));
                        if (!state.getFluidState().isEmpty()) return false;
                        if (state.isFaceSturdy(level,cell,Direction.UP)) { solid=true; break; }
                    }
                    if (!solid) return false;
                }
            }
            if (!box(level,cell,x,y,z,nose,-14,12,10,1,16)) return false;
        }
        // TAOV first places the WEST-facing ship around its centre of mass, then turns it.
        if (!assembly(level,cell,x,y,z,Direction.WEST) ||
                nose!=Direction.WEST && !assembly(level,cell,x,y,z,nose)) return false;
        AABB body=new AABB(x-14,y,z-14,x+15,y+18,z+15);
        for (Object ship:VsPhysics.allShips(level)) {
            AABB bounds=VsPhysics.worldBounds(ship);
            if (bounds!=null && bounds.intersects(body)) return false;
        }
        return !checkFeet || level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,body,
                e->e.isAlive() && !e.isSpectator()).isEmpty();
    }

    private static boolean assembly(ServerLevel level,BlockPos.MutableBlockPos p,int x,int y,int z,Direction d) {
        return box(level,p,x,y,z,d,-42,-6,2,12,16)
                && box(level,p,x,y,z,d,5,10,17,8,11)
                && box(level,p,x,y,z,d,-7,-2,18,8,11)
                && box(level,p,x,y,z,d,-7,12,6,8,17);
    }

    private static boolean box(ServerLevel level,BlockPos.MutableBlockPos p,int x,int y,int z,Direction d,
                               int from,int to,int width,int bottom,int top) {
        int dx=d.getStepX(),dz=d.getStepZ();
        for (int f=from;f<=to;f++) for (int r=-width;r<=width;r++) {
            int px=x+dx*f-dz*r,pz=z+dz*f+dx*r;
            if (!level.getWorldBorder().isWithinBounds(p.set(px,y,pz))
                    || level.getChunkSource().getChunkNow(px>>4,pz>>4)==null) return false;
            for (int h=bottom;h<=top;h++) {
                var state=level.getBlockState(p.set(px,y+h,pz));
                if (!state.isAir() && (!state.getFluidState().isEmpty() || !state.getCollisionShape(level,p).isEmpty()))
                    return false;
            }
        }
        return true;
    }
}
