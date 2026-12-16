import com.yourname.radaraddon.campaign.city.*;
import java.util.*;

/** Run via run.py. Actual veto predicates, dependency state machine, retry logic and dry rectangle.
 * The world, block/tag/property lookups and protection services below are controlled fixtures. */
public final class WorkCheck implements CityPondDependencyAccess<Object> {
    private static int checks;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("check " + checks);
        checks++;
    }
    static final int AIR=0, FLUID=1, PLANT=2, NATURAL=3, KEEP=4;
    static final class BlockPos {
        int x, y, z;
        void set(int x, int y, int z) { this.x=x; this.y=y; this.z=z; }
        void set(BlockPos p) { set(p.x,p.y,p.z); }
        int getX(){return x;} int getY(){return y;} int getZ(){return z;}
    }
    static final class ChunkPos {
        static int getX(long key){return (int)key;}
        static int getZ(long key){return (int)(key>>>32);}
    }
    static final class LiquidBlock {}
    static final class Blocks { static final BlockState AIR = new BlockState(2); }
    static final class BlockTags { static final int LOGS=1, LEAVES=2, FLOWERS=3, SAPLINGS=4, SNOW=5; }
    record BlockState(int bits) {
        static final LiquidBlock WATER = new LiquidBlock();
        boolean isAir(){return (bits&2)!=0;}
        BlockState getFluidState(){return this;}
        boolean isEmpty(){return (bits&4)==0;}
        Object getBlock(){return (bits&8)!=0?WATER:this;}
        boolean hasBlockEntity(){return (bits&256)!=0;}
        boolean is(int tag){return (bits&8192)!=0;}
        boolean canBeReplaced(){return (bits&16384)!=0;}
        float getDestroySpeed(Level l,BlockPos p){return (bits&4096)!=0?-1:1;}
        BlockState defaultBlockState(){return this;}
    }
    static final class LevelChunk {
        BlockState state;
        BlockState getBlockState(BlockPos p) {return state;}
    }
    static final class Level {
        final LevelChunk chunk = new LevelChunk();
        boolean missing, shipyard;
        int lookups, claims;
        Level getChunkSource(){return this;}
        LevelChunk getChunkNow(int x,int z){lookups++;return missing?null:chunk;}
        int getMinBuildHeight(){return -64;}
        int getMaxBuildHeight(){return 320;}
        boolean isOutsideBuildHeight(BlockPos p){return p.y<getMinBuildHeight()||p.y>=getMaxBuildHeight();}
    }
    static final class VS2ReflectionHelper {
        static boolean isShipyardClaimChunk(Level l,int x,int z){l.claims++;return l.shipyard;}
    }
    static final class CampaignVillages {
        static boolean owns(Level l,BlockPos p){return (l.chunk.state.bits&1)!=0;}
    }
    static final class CampaignProtection {
        static boolean locked(Level l,BlockPos p){return (l.chunk.state.bits&32)!=0;}
    }
    static final class CampaignRoads {
        static boolean placedByRoads(Level l,BlockPos p,BlockState s){return (s.bits&64)!=0;}
    }
    static final class CampaignNatural {
        static boolean groundOrDeposit(BlockState s){return (s.bits&512)!=0;}
        static boolean plant(BlockState s){return (s.bits&1024)!=0;}
    }
    final Level level = new Level();
    final BlockPos pos = new BlockPos();
    LevelChunk chunk(int x,int z){return level.getChunkNow(x>>4,z>>4);}
    boolean waterPlant(BlockState s){return (s.bits&16)!=0;}
    boolean treePart(LevelChunk c,BlockState s,int x,int y,int z){return (s.bits&128)!=0;}
    boolean tallPlant(BlockState s){return (s.bits&2048)!=0;}
    int keep(String why,BlockState s){return KEEP;}
    // INSERT GROUND

    private void decisions() {
        long key = -1L;
        level.missing = true;
        check(cityChunk(key)==null);
        level.missing=false; level.shipyard=true;
        check(cityChunk(key)==null);
        level.shipyard=false;
        var p = new BlockPos();
        p.set(-16, -64, -1);
        level.lookups = level.claims = 0;
        var c = cityChunk(key);
        check(c!=null);
        for (int bits=0; bits<32768; bits++) {
            var s = c.state = new BlockState(bits);
            boolean old = classify(p.x,p.y,p.z)==KEEP && !CampaignRoads.placedByRoads(level,p,s);
            boolean now = cityKeep(c,p,s);
            if (old!=now) throw new AssertionError("bit pattern "+bits);
            checks++;
        }
        check(level.lookups==32769 && level.claims==32769);
        p.y=320;check(cityKeep(c,p,c.state));
        p.y=-65;check(cityKeep(c,p,c.state));
        System.out.println("32768 decisions equal. Chunk / VS lookups per 1024-cell slice: 1024 -> 1.");
    }

    record CityHeights(int x0,int z0,int size,int[] water) {
        boolean wet(int x,int z){return water[(x-x0)*size+z-z0]>0;}
    }
    final Map<Long, Long> retryAt = new HashMap<>();
    final CityPondDependencies<Object> dependencies = new CityPondDependencies<>(this);
    final Set<Long> held = new HashSet<>(), resident = new HashSet<>();
    public boolean prepare(Object w,long key,UUID id){held.add(key);return resident.contains(key);}
    public void release(Object w,long key,UUID id){check(held.remove(key));}
    // INSERT PONDS

    private void retries() {
        var a = new CityPondPos(-1,64,0);
        var b = new CityPondPos(16,64,0);
        var deps=dependencies;
        deps.begin(this,0,10,false);
        retryAt.put(0L,30L);
        check(postponed(0,11,false));
        deps.missing(a);deps.missing(b);
        resident.add(CityPondDependencies.chunk(a));
        deps.begin(this,0,11,false);
        check(postponed(0,11,false));
        resident.add(CityPondDependencies.chunk(b));
        deps.begin(this,0,12,false);
        check(!postponed(0,12,false) && retryAt.isEmpty());
        deps.release();check(held.isEmpty() && !deps.ready());
        for (int delay=1;delay<=20;delay++) {
            resident.clear();deps.begin(this,0,0,true);
            check(!deps.holdFill(a));
            retryAt.put(0L,20L);
            for(int tick=1;tick<=delay;tick++) {
                if(tick==delay)resident.add(CityPondDependencies.chunk(a));
                deps.begin(this,0,tick,true);
                check(postponed(0,tick,false)==(tick<delay));
            }
            check(deps.holdFill(a));
            retryAt.put(0L,40L);
            check(postponed(0,21,true) && !postponed(0,40,true));
            deps.release();check(held.isEmpty());
        }
        deps.begin(this,0,41,false);
        for(int i=1;i<=5;i++)deps.missing(new CityPondPos(i*16,0,0));
        check(deps.requestedCount()==4 && deps.refusal()!=null && !deps.ready());
        deps.release();
        System.out.println("Pond dependency available at tick 1..20, resumed at 1..20. Save retry still 20 ticks.");
    }

    private static int oldSweep(CityHeights h,int x0,int z0) {
        Set<Long> cells=new HashSet<>();
        for(int x=x0;x<x0+16;x++)for(int z=z0;z<z0+16;z++)
            for(int u=x-3;u<=x+3;u++)for(int v=z-3;v<=z+3;v++)
                if(u>=h.x0&&u<h.x0+h.size&&v>=h.z0&&v<h.z0+h.size&&h.wet(u,v))
                    cells.add(((long)u<<32)|(v&0xffffffffL));
        return cells.size();
    }
    private static long timed(CityHeights h,boolean old,int n) {
        long t=System.nanoTime();
        int errors=0;
        for(int i=0;i<n;i++) {
            int x=(i&3)-16,z=(i&1)-16;
            errors+=old?oldSweep(h,x,z):dry(h,x,z)?0:1;
        }
        check(errors==0);
        return System.nanoTime()-t;
    }
    private static void rectangles() {
        var h=new CityHeights(-23,-23,40,new int[1600]);
        for(int i=0;i<h.water.length;i++) {
            h.water[i]=1;
            check(dry(h,-16,-16)==(oldSweep(h,-16,-16)==0));
            h.water[i]=0;
        }
        check(dry(h,80,80));
        for(int i=0;i<5;i++) {timed(h,true,100);timed(h,false,100);}
        long[] old=new long[7], fast=new long[7];
        for(int i=0;i<7;i++) {
            if((i&1)==0)old[i]=timed(h,true,512);
            fast[i]=timed(h,false,512);
            if((i&1)!=0)old[i]=timed(h,true,512);
        }
        Arrays.sort(old);Arrays.sort(fast);
        System.out.printf(Locale.ROOT,"Dense 256-column dry sweep, 512 chunks synthetic median: %.3f -> %.3f ms%n",
                old[3]/1e6,fast[3]/1e6);
    }
    public static void main(String[] args) {
        var test = new WorkCheck();
        test.decisions();test.retries();rectangles();
        System.out.println("Passed "+checks+" checks");
    }
}
