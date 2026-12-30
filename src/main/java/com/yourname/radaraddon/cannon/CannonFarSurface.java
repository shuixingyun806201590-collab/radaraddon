package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.dhground.DhGroundServer;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.ArrayDeque;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Server thread only. One 4x4 LRU per level, one generator allowance across all levels. */
final class CannonFarSurface {
    static final int CAPACITY = 16384;
    static final int PER_TICK = 8;
    private static final int UNKNOWN = Integer.MIN_VALUE;
    private static final int COARSE = 8, FINE = 4, NEAR = 16;
    private static final Contact PENDING = new Contact(null,false,0);
    private final Long2IntLinkedOpenHashMap columns = new Long2IntLinkedOpenHashMap(512);
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    private final Budget budget;
    private final Heights cached, generate, heights = this::column;
    private final int sea, ceiling;

    // Retry distinct misses in FIFO order before new volleys. Rotate levels so a busy one
    // cannot starve the next. Each deferred shot waits at its first unresolved interval.
    static final class Budget {
        private final ArrayDeque<CannonFarSurface> waiting = new ArrayDeque<>();
        private int left = PER_TICK;

        void beginTick() {
            left = PER_TICK;
            for (int n=0; n<PER_TICK && !waiting.isEmpty(); n++) {
                var terrain=waiting.removeFirst();
                long key=terrain.pending.removeFirstLong();
                if (!terrain.pending.isEmpty()) waiting.addLast(terrain);
                terrain.column((int)(key>>32),(int)key);
            }
        }
    }

    CannonFarSurface(ServerLevel level, Budget budget) {
        this(budget,level.getSeaLevel(),level.getMaxBuildHeight(),
                (x,z)->DhGroundServer.cachedSurface(level,x,z),
                (x,z)->{
                    var source=level.getChunkSource();
                    return source.getGenerator().getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,
                            level,source.randomState());
                });
    }

    CannonFarSurface(Budget budget,int sea,int ceiling,Heights cached,Heights generate) {
        this.budget=budget;
        this.sea=sea;
        this.ceiling=ceiling;
        this.cached=cached;
        this.generate=generate;
        columns.defaultReturnValue(UNKNOWN);
    }

    // Grid coordinates, not chunk coordinates. Bit zero distinguishes water at equal height.
    int column(int gx, int gz) {
        long key = ((long)gx << 32) | (gz & 0xffffffffL);
        int value = columns.getAndMoveToFirst(key);
        if (value != UNKNOWN) return value;
        if (pending.contains(key)) return UNKNOWN;
        int x = gx * 4 + 2, z = gz * 4 + 2;
        int top = cached.column(x,z);
        if (top == UNKNOWN) {
            if (budget.left == 0) {
                if (pending.size()<AutocannonBallisticsManager.LIMIT && pending.add(key) && pending.size()==1)
                    budget.waiting.addLast(this);
                return UNKNOWN;
            }
            budget.left--;
            top = generate.column(x,z);
        }
        value = pack(top,sea);
        if (columns.size() >= CAPACITY) columns.removeLastInt();
        columns.putAndMoveToFirst(key,value);
        return value;
    }

    void invalidate(int cx, int cz) {
        for (int x=cx*4;x<cx*4+4;x++) for (int z=cz*4;z<cz*4+4;z++) {
            long key=((long)x << 32) | (z & 0xffffffffL);
            columns.remove(key);
            if (pending.remove(key) && pending.isEmpty()) budget.waiting.remove(this);
        }
    }

    void detach() {
        budget.waiting.remove(this);
        pending.clear();
    }

    static int pack(int top, int sea) { return (Math.max(top,sea)<<1) | (top<=sea ? 1 : 0); }

    @FunctionalInterface interface Heights { int column(int gx,int gz); }
    record Contact(Vec3 point, boolean water, double fraction) {
        boolean pending() { return point==null; }
    }

    Contact first(Vec3 a, Vec3 b, double limit) {
        if (limit<=0) return null;
        if (a.y<=sea) return new Contact(new Vec3(a.x,sea,a.z),true,0);
        double low=Math.min(a.y,a.y+(b.y-a.y)*limit);
        if (low>ceiling) return null;
        return low<=sea+NEAR ? scan(heights,a,b,0,limit,FINE) : first(heights,a,b,limit);
    }

    static Contact first(Heights heights,Vec3 a,Vec3 b,double limit) {
        return scan(heights,a,b,0,limit,COARSE);
    }

    /** Horizontal grid traversal. A vertical dive needs one column, regardless of its length.
     * Only refine a low interval against the original 4-block cells, in flight order. */
    private static Contact scan(Heights heights,Vec3 a,Vec3 b,double lo,double limit,int size) {
        double dx=b.x-a.x, dy=b.y-a.y, dz=b.z-a.z;
        double tx=border(a.x,dx,lo,size), tz=border(a.z,dz,lo,size);
        while (lo<limit) {
            double hi=Math.min(limit,Math.min(tx,tz));
            // Sample the ray itself just inside each outgoing edge. A short or vertical
            // segment must not inherit the elevation of an unrelated corner of the cell.
            double sample=size==FINE ? (lo+hi)*.5 : hi-(hi-lo)*1.e-7;
            int gx=(int)Math.floor((a.x+sample*dx)/FINE);
            int gz=(int)Math.floor((a.z+sample*dz)/FINE);
            int col=heights.column(gx,gz);
            if (col==UNKNOWN) return lo==0 ? PENDING : new Contact(null,false,lo);
            int top=col>>1;
            double y=a.y+dy*lo, low=Math.min(y,a.y+dy*hi);
            if (size==COARSE && low<=top+NEAR) {
                Contact hit=scan(heights,a,b,lo,hi,FINE);
                if (hit!=null) return hit;
            } else if (low<=top) {
                double t=y<=top ? lo : Math.min(hi,Math.max(lo,(top-a.y)/dy));
                return new Contact(new Vec3(a.x+t*dx,top,a.z+t*dz),(col&1)!=0,t);
            }
            if (tx<=hi) tx+=size/Math.abs(dx);
            if (tz<=hi) tz+=size/Math.abs(dz);
            lo=hi;
        }
        return null;
    }

    private static double border(double p,double d,double lo,int size) {
        if (d==0) return Double.POSITIVE_INFINITY;
        double cell=(p+d*lo)/size;
        double edge=d>0 ? Math.floor(cell)+1 : Math.ceil(cell)-1;
        double t=(edge*size-p)/d;
        return t>lo ? t : t+size/Math.abs(d);
    }
}
