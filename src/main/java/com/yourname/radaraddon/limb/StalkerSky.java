package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreGround;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Single, bounded server-thread survey. Never acquire a ticket for a destination or trace through a missing column. */
final class StalkerSky implements CoreGround {
    private final ServerLevel level;
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private LevelChunk last;
    private int remaining=7800, hulls=128;

    StalkerSky(ServerLevel level) { this.level=level; }

    @Override public double top(int x,int z) {
        if (--remaining<0 || !level.getWorldBorder().isWithinBounds(pos.set(x,0,z))) return Double.NaN;
        if (last==null || last.getPos().x!=(x>>4) || last.getPos().z!=(z>>4))
            last=LoadedBlocks.chunk(level,x>>4,z>>4);
        if (last==null) return Double.NaN;
        int y=last.getHeight(Heightmap.Types.MOTION_BLOCKING,x&15,z&15);
        return y<level.getMinBuildHeight() ? Double.NaN : y+1;
    }

    @Override public boolean solid(int x,int y,int z) {
        var state=LoadedBlocks.state(level,pos.set(x,y,z));
        return state!=null && state.getFluidState().isEmpty() && !state.is(BlockTags.LEAVES)
                && state.isFaceSturdy(level,pos,Direction.UP);
    }

    boolean free(long own,StalkerLanding spot,double height) {
        double r=StalkerLanding.RADIUS;
        AABB bay=new AABB(spot.x()-r,spot.y(),spot.z()-r,spot.x()+r,spot.y()+height+6,spot.z()+r);
        Vec3 from=new Vec3(bay.minX,bay.minY,bay.minZ), to=new Vec3(bay.maxX,bay.maxY,bay.maxZ);
        for (Object other:VsPhysics.rayShips(level,from,to)) {
            if (--hulls<0) return false;
            if (VsPhysics.shipId(other)==own || !VsPhysics.isShipInDimension(level,other)) continue;
            AABB bounds=VsPhysics.worldBounds(other);
            if (bounds!=null && bay.intersects(bounds)) return false;
        }
        return true;
    }

    /** Check loaded airships and other VS bodies above the route as well as vessels on the pad. */
    boolean overhead(long own,StalkerLanding spot,double sx,double floor,double sz,double height,double top) {
        double dx=spot.x()-sx,dz=spot.z()-sz, distance=Math.hypot(dx,dz);
        double ux=distance<.01 ? 1 : dx/distance, uz=distance<.01 ? 0 : dz/distance;
        double low=Math.min(spot.y(),floor);
        // The VS ray grid pads every entry by 64 blocks. Two height bands enclose the swept volume.
        double span=top-low;
        if (span>220) return false;
        int bands=span>110 ? 2 : 1;
        for (int i=0;i<bands;i++) {
            double mid=low+(i+.5)*span/bands;
            for (Object other:VsPhysics.rayShips(level,new Vec3(sx,mid,sz),new Vec3(spot.x(),mid,spot.z()))) {
                if (--hulls<0) return false;
                if (VsPhysics.shipId(other)==own || !VsPhysics.isShipInDimension(level,other)) continue;
                AABB b=VsPhysics.worldBounds(other);
                if (b==null || b.minY>top || b.maxY<=low) continue;
                double x=(b.minX+b.maxX)*.5-sx,z=(b.minZ+b.maxZ)*.5-sz,d=x*ux+z*uz;
                double r=StalkerLanding.RADIUS+.5*Math.hypot(b.getXsize(),b.getZsize());
                if (d< -r || d>distance+r || Math.abs(z*ux-x*uz)>r) continue;
                if (b.maxY>spot.clearance(d,r,distance,floor,height)) return false;
            }
        }
        return true;
    }
}
