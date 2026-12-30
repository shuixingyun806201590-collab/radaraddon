package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.dhground.DhGroundServer;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Server-thread only, one bounded generator cache per level. Never consult terrain files. */
final class CannonFarSurface {
    static final int CAPACITY = 16384;
    private final Long2IntLinkedOpenHashMap columns = new Long2IntLinkedOpenHashMap(512);
    private final ServerLevel level;

    CannonFarSurface(ServerLevel level) {
        this.level = level;
        columns.defaultReturnValue(Integer.MIN_VALUE);
    }

    // Grid coordinates, not chunk coordinates. Bit zero distinguishes water at equal height.
    int column(int gx, int gz) {
        long key = ((long)gx << 32) | (gz & 0xffffffffL);
        int value = columns.getAndMoveToFirst(key);
        if (value != Integer.MIN_VALUE) return value;
        int x = gx * 4 + 2, z = gz * 4 + 2;
        int top = DhGroundServer.cachedSurface(level,x,z);
        if (top == Integer.MIN_VALUE) {
            var source = level.getChunkSource();
            top = source.getGenerator().getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,
                    level,source.randomState());
        }
        int sea = RadarSeaMask.seaLevelAt(level,x,z);
        value = pack(top,sea);
        if (columns.size() >= CAPACITY) columns.removeLastInt();
        columns.putAndMoveToFirst(key,value);
        return value;
    }

    void invalidate(int cx, int cz) {
        for (int x=cx*4;x<cx*4+4;x++) for (int z=cz*4;z<cz*4+4;z++)
            columns.remove(((long)x << 32) | (z & 0xffffffffL));
    }

    static int pack(int top, int sea) { return (Math.max(top,sea)<<1) | (top<=sea ? 1 : 0); }

    @FunctionalInterface interface Heights { int column(int gx,int gz); }
    record Contact(Vec3 point, boolean water, double fraction) {}

    /** Step at most four blocks. Split at grid boundaries too, including short diagonal crossings.
     * The midpoint selects the owned cell even at a negative or unloaded chunk edge. */
    static Contact first(Heights heights, Vec3 a, Vec3 b, double limit) {
        double dx=b.x-a.x, dy=b.y-a.y, dz=b.z-a.z;
        double step=4/Math.sqrt(dx*dx+dy*dy+dz*dz);
        double tx=border(a.x,dx), tz=border(a.z,dz);
        for (double lo=0;lo<limit;) {
            double hi=Math.min(limit,Math.min(lo+step,Math.min(tx,tz)));
            double mid=(lo+hi)*.5;
            int col=heights.column((int)Math.floor((a.x+mid*dx)/4),(int)Math.floor((a.z+mid*dz)/4));
            int top=col>>1;
            if (a.y+dy*lo<=top || a.y+dy*hi<=top) {
                if (a.y+dy*lo<=top) hi=lo;
                while (hi-lo>1e-5) {
                    double t=(lo+hi)*.5;
                    if (a.y+dy*t<=top) hi=t; else lo=t;
                }
                return new Contact(new Vec3(a.x+hi*dx,top,a.z+hi*dz),(col&1)!=0,hi);
            }
            if (tx<=hi) tx+=4/Math.abs(dx);
            if (tz<=hi) tz+=4/Math.abs(dz);
            lo=hi;
        }
        return null;
    }

    private static double border(double p,double d) {
        if (d==0) return Double.POSITIVE_INFINITY;
        double edge=d>0 ? Math.floor(p/4)+1 : Math.ceil(p/4)-1;
        return (edge*4-p)/d;
    }
}
