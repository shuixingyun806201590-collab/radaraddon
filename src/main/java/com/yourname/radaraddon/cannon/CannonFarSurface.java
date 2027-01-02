package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.dhground.DhGroundServer;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.ArrayDeque;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** The server owns all level access, scheduling and 4x4 LRU operations. */
final class CannonFarSurface {
    static final int CAPACITY = 16384;
    static final int PER_TICK = 8;
    static final int UNKNOWN = Integer.MIN_VALUE;
    private static final int COARSE = 8, FINE = 4, NEAR = 16;
    private static final Contact PENDING = new Contact(null,false,0);
    private final Long2IntLinkedOpenHashMap columns = new Long2IntLinkedOpenHashMap(CAPACITY);
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    private final Long2ObjectOpenHashMap<CannonHeightJob> inFlight = new Long2ObjectOpenHashMap<>();
    private final Budget budget;
    private final Heights cached, generate, heights = this::column;
    private final int sea, ceiling;

    // Keep a fair FIFO per dimension. Completed but unpublished jobs still count against both bounds.
    static final class Budget {
        private static final int WINDOW = 2 * PER_TICK;
        private final ArrayDeque<CannonFarSurface> waiting = new ArrayDeque<>();
        private ConcurrentLinkedQueue<CannonHeightJob> done = new ConcurrentLinkedQueue<>();
        private Executor worker;
        private int queued, outstanding, left = PER_TICK;

        Budget() {}
        Budget(Executor worker) { this.worker = worker; }

        private void submit(CannonFarSurface terrain, long key) {
            if (worker == null) {
                worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(WINDOW), task -> {
                    Thread t = new Thread(task, "radaraddon-base-height-cannon");
                    t.setDaemon(true);
                    t.setPriority(Thread.NORM_PRIORITY - 1);
                    return t;
                });
            }
            var job = new CannonHeightJob(terrain, key, terrain.generate, done);
            terrain.inFlight.put(key, job);
            outstanding++;
            left--;
            worker.execute(job);
        }

        void beginTick() {
            // Drain even invalidated answers in the same tick. Never wait for a running job.
            for (int n=0; n<WINDOW; n++) {
                var job = done.poll();
                if (job == null) break;
                outstanding--;
                var terrain = job.owner;
                if (terrain != null && terrain.inFlight.remove(job.key, job)) {
                    // A real heightmap or a completed terrain tile may have arrived in the meantime.
                    int current = terrain.cachedTop(job.key);
                    int top = current != UNKNOWN ? current : job.top;
                    if (top != UNKNOWN) terrain.store(job.key, top);
                }
            }
            left = PER_TICK;
            for (int n=0; n<PER_TICK && outstanding < WINDOW && !waiting.isEmpty(); n++) {
                var terrain = waiting.removeFirst();
                long key = terrain.pending.removeFirstLong();
                queued--;
                if (!terrain.pending.isEmpty()) waiting.addLast(terrain);
                int top = terrain.cachedTop(key);
                if (top != UNKNOWN) terrain.store(key, top);
                else submit(terrain, key);
            }
        }

        void close() {
            if (worker instanceof ThreadPoolExecutor pool) pool.shutdownNow();
            worker = null;
            // A slow calculation from a previous world can only publish to its old queue.
            done = new ConcurrentLinkedQueue<>();
            waiting.clear();
            queued = outstanding = 0;
            left = PER_TICK;
        }
    }

    CannonFarSurface(ServerLevel level, Budget budget) {
        this(budget,seaLevel(level),level.getMaxBuildHeight(),
                (x,z)->{
                    var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                    if (chunk != null && chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE))
                        return chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1;
                    return DhGroundServer.cachedSurface(level,x,z);
                }, CannonHeightSource.capture(level));
    }

    private static int seaLevel(ServerLevel level) {
        var generator = level.getChunkSource().getGenerator();
        // Level.getSeaLevel() is hardcoded to 63 even on FlatLevelSource (y=-60 superflat),
        // which otherwise places an invisible water/impact ceiling 123 blocks up in the sky.
        if (!(generator instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator)) {
            return level.getMinBuildHeight();
        }
        return generator.getSeaLevel();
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
        if (pending.contains(key) || inFlight.containsKey(key)) return UNKNOWN;
        int top = cachedTop(key);
        if (top != UNKNOWN) return store(key, top);
        // A shot refused admission will retry this same interval on the next tick.
        if (budget.queued + budget.outstanding < AutocannonBallisticsManager.LIMIT) {
            if (budget.left > 0 && budget.outstanding < Budget.WINDOW) {
                budget.submit(this, key);
            } else {
                pending.add(key);
                budget.queued++;
                if (pending.size() == 1) budget.waiting.addLast(this);
            }
        }
        return UNKNOWN;
    }

    private int cachedTop(long key) {
        return cached.column((int)(key >> 32) * 4 + 2, (int)key * 4 + 2);
    }

    private int store(long key, int top) {
        int value = pack(top,sea);
        if (columns.size() >= CAPACITY) columns.removeLastInt();
        columns.putAndMoveToFirst(key,value);
        return value;
    }

    void invalidate(int cx, int cz) {
        for (int x=cx*4;x<cx*4+4;x++) for (int z=cz*4;z<cz*4+4;z++) {
            long key=((long)x << 32) | (z & 0xffffffffL);
            columns.remove(key);
            if (pending.remove(key)) {
                budget.queued--;
                if (pending.isEmpty()) budget.waiting.remove(this);
            }
            var job = inFlight.remove(key);
            if (job != null) job.owner = null;
        }
    }

    void detach() {
        budget.waiting.remove(this);
        budget.queued -= pending.size();
        pending.clear();
        for (var job : inFlight.values()) job.owner = null;
        inFlight.clear();
        columns.clear();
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
