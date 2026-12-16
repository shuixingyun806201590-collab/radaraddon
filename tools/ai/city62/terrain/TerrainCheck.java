package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntToLongFunction;

/** See check.py for the baseline and the Minecraft substitutions. No game bootstrap. */
public final class TerrainCheck {
    static final DensityFixture oldField = new BeforeField(), newField = new AfterField();
    static final Object owner = new Object();
    static long points, changes, writes, marks, chunks;
    static volatile long result;

    static ContinentGuide guide(int version, int cell, int count) {
        int n = 256;
        float[] coast = new float[n*n], flat = new float[n*n];
        Arrays.fill(coast, 600);
        float[] x = new float[count], z = new float[count], width = new float[count], level = new float[count];
        for (int i=0; i<count; i++) {
            x[i] = i*4 - 512;
            z[i] = (float)(7 + 14*Math.sin(i*.06));
            width[i] = 58 + i%5;
            level[i] = 125 - i/6;
        }
        double[] xs = {-3100,3100,3100,-3100}, zs = {-3100,-3100,3100,3100};
        return new ContinentGuide(version, 146, xs, zs, -128*cell+3, -128*cell+7, n,n,cell,
                coast,flat,flat,flat,flat,flat,x,z,width,level,new int[]{0,count},
                version < 3 || count == 0 ? new ContinentLake[0] : new ContinentLake[]{
                        new ContinentLake(10,328,157,113,.7,94,28,44,5,.26,false)});
    }

    static TerrainWorldSnapshot snapshot(ContinentGuide guide, int east) {
        var table = ZoneDistanceTable.build(new double[]{-3200,east}, new double[]{-3200,3200},
                (x,z) -> Math.max(Math.max(x-east,-3200-x),Math.abs(z)-3200));
        TerrainWorldSnapshot.begin(owner,146);
        TerrainWorldSnapshot.publish(owner,146,table,guide);
        return Objects.requireNonNull(TerrainWorldSnapshot.capture(owner,146));
    }

    static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void compareDensity(int[][] cells) {
        var cursor = new FunctionContext();
        double[] a = new double[128], b = new double[128];
        for (int[] cell : cells) for (int dir : new int[]{1,-1}) {
            cursor.x = cell[0]; cursor.z = cell[1]; cursor.dir = dir;
            for (int layer=0;layer<48;layer++) {
                cursor.y = dir > 0 ? -64+layer*8 : 319-layer*8;
                oldField.fillArray(a,cursor); newField.fillArray(b,cursor);
                for (int i=0; i<128; i++) {
                    cursor.forIndex(i);
                    double v = oldField.compute(cursor), w = newField.compute(cursor);
                    if (bits(v)!=bits(w) || bits(a[i])!=bits(b[i])) throw new AssertionError("density " + cursor);
                    if (bits(v)!=bits(cursor.value())) changes++;
                    points+=2;
                }
            }
        }
    }

    static long bits(double value) { return Double.doubleToRawLongBits(value); }

    static void compareChunks(TerrainWorldSnapshot world) {
        for (int x : new int[]{-4096,-144,-32,-16,0,16,48,96,144,640,3136,3264,4096}) {
            for (int z : new int[]{-960,-32,-16,0,16,32,224,320,368,448}) {
                int top = ((x+z)&32)==0 ? 320 : 99;
                ProtoChunk a = new ProtoChunk(x,z,top), b = new ProtoChunk(x,z,top);
                var region = new WorldGenRegion(world);
                BeforeSurface.beforeCarvers(region,a,null); AfterSurface.beforeCarvers(region,b,null);
                for (int i=0;i<256;i++) for (int y : new int[]{-1,73}) {
                    int px=x+i%16, pz=z+i/16;
                    require(a.mask.additional.test(px,y,pz)==b.mask.additional.test(px,y,pz), "mask");
                }
                for (int pass=0;pass<2;pass++) {
                    boolean first = BeforeSurface.fillWater(a,world), second = AfterSurface.fillWater(b,world);
                    if (first!=second || a.hash!=b.hash || a.primes!=b.primes || a.writes!=b.writes
                            || a.marks!=b.marks || !Arrays.equals(a.state,b.state) || (pass==1 && second))
                        throw new AssertionError("water "+x+" "+z+" pass "+pass);
                }
                chunks++; writes+=a.writes; marks+=a.marks;
            }
        }
    }

    static long density(int side, int[][] cells) {
        DensityFixture field = side==0 ? oldField : newField;
        var cursor = new FunctionContext();
        double[] out = new double[128];
        long sum=0;
        for(int pass=0;pass<24;pass++) for (int[] cell:cells) {
            cursor.x=cell[0]; cursor.z=cell[1]; cursor.dir=1;
            for (cursor.y=-64;cursor.y<320;cursor.y+=8) {
                field.fillArray(out,cursor);
                for (double d:out) sum+=bits(d);
            }
        }
        return sum;
    }

    static long columns(int side, int[][] cells) {
        DensityFixture field = side==0 ? oldField : newField;
        var cursor = new FunctionContext();
        long sum=0;
        for(int pass=0;pass<12;pass++) for (int[] cell:cells) for (int dx=0;dx<12;dx++) {
            cursor.x=cell[0]+dx; cursor.z=cell[1];
            for (cursor.y=319;cursor.y>=-64;cursor.y--) sum+=bits(field.compute(cursor));
        }
        return sum;
    }

    static long water(int side, TerrainWorldSnapshot world, ProtoChunk[] samples) {
        long sum=0;
        for(int pass=0; pass<48; pass++) for(ProtoChunk chunk:samples) {
            chunk.reset();
            if(side==0) BeforeSurface.fillWater(chunk,world);
            else AfterSurface.fillWater(chunk,world);
            sum += chunk.hash;
        }
        return sum;
    }

    static void bench(String label, IntToLongFunction action) {
        long[][] ns=new long[2][7];
        for(int i=-4;i<7;i++) {
            long first=0;
            for(int j=0;j<2;j++) {
                int side=(i+j)&1;
                long start=System.nanoTime();
                long value=action.applyAsLong(side);
                long elapsed=System.nanoTime()-start;
                if (j==0) first=value;
                else require(first==value,"timed differential "+label);
                if (i>=0) ns[side][i]=elapsed;
                result=value;
            }
        }
        Arrays.sort(ns[0]); Arrays.sort(ns[1]);
        System.out.printf(Locale.ROOT,"%s median %.3f -> %.3f ms (%.2fx)%n",label,
                ns[0][3]/1e6,ns[1][3]/1e6,(double)ns[0][3]/ns[1][3]);
    }

    public static void main(String[] args) {
        ContinentGuide guide=guide(3,32,257);
        var main=snapshot(guide,3200);
        var edge=snapshot(guide,-61);
        var outside=snapshot(guide,-132);
        WonderSite site=Objects.requireNonNull(WonderLayout.forGuide(guide).at(672,672,300));
        int[][] cells={{0,0},{-20,8},{-300,-32},{-1,319},{100,366},{800,-256},
                {site.x(),site.z()},{site.x()+80,site.z()-32},{site.x()-site.radius(),site.z()}};
        for (var world : List.of(main,edge,outside,main,snapshot(guide(2,32,257),3200),
                snapshot(guide(3,8,257),3200),snapshot(guide(3,32,0),3200))) {
            try (var scope=TerrainWorldSnapshot.bind(world)) {
                compareDensity(cells);
                compareChunks(world);
            }
        }
        require(changes>0 && writes>0 && marks>0,"trivial samples");
        var jobs=new ArrayList<CompletableFuture<Void>>();
        for (var world : List.of(main,outside)) jobs.add(CompletableFuture.runAsync(()->{
            try(var scope=TerrainWorldSnapshot.bind(world)) {
                require(density(0,cells)==density(1,cells),"concurrent world binding");
            }
        }));
        jobs.forEach(CompletableFuture::join);
        System.out.printf("exact samples=%d affected=%d chunks=%d writes=%d marks=%d%n",points,changes,chunks,writes,marks);
        try (var scope=TerrainWorldSnapshot.bind(main)) {
            bench("4x4x8 density mix",side->density(side,cells));
            bench("single-point vertical mix",side->columns(side,cells));
            ProtoChunk[] samples={new ProtoChunk(0,0,320),new ProtoChunk(224,0,320),new ProtoChunk(-80,16,320),
                    new ProtoChunk(0,320,320),new ProtoChunk(112,368,320),new ProtoChunk(0,448,320),new ProtoChunk(800,-960,320)};
            bench("river/lake/shore/dry mix",side->water(side,main,samples));
        }
    }
}

interface ContextProvider { FunctionContext forIndex(int i); }
class FunctionContext implements ContextProvider {
    int x,y,z,dir,index;
    public FunctionContext forIndex(int i) { index=i; return this; }
    int blockX() { return x+(index&3); }
    int blockZ() { return z+((index>>2)&3); }
    int blockY() { return y+dir*(index>>4); }
    double value() { return (72-blockY())*.013+(blockX()%7-blockZ()%5)*.03; }
    public String toString() { return blockX()+","+blockY()+","+blockZ(); }
}

abstract class DensityFixture {
    enum Role {CONTINENTS,EROSION,RIDGES,OFFSET,BASE_3D,ENTRANCES,TEMPERATURE,VEGETATION,FINAL,TOP_SLIDE}
    final Role role=Role.FINAL;
    final Optional<DensityFixture> erosion=Optional.empty(), ridges=Optional.empty();
    final FunctionInput input=new FunctionInput();
    abstract double compute(FunctionContext context);
    abstract void fillArray(double[] values, ContextProvider cursor);
}

class FunctionInput {
    double compute(FunctionContext c) { return c.value(); }
    void fillArray(double[] out, ContextProvider c) {
        for (int i=0;i<out.length;i++) out[i]=compute(c.forIndex(i));
    }
}

class SurfaceFixture {
    static TerrainWorldSnapshot snapshot(WorldGenRegion region) { return region.world(); }
}
record WorldGenRegion(TerrainWorldSnapshot world) {}
class GenerationStep { enum Carving { AIR } }
class CarvingMask {
    interface Mask {boolean test(int x,int y,int z);}
    Mask additional=(x,y,z)->y<0;
    void setAdditionalMask(Mask m) { additional=m; }
}
enum ChunkStatus {
    CARVERS,FEATURES;
    boolean isOrAfter(ChunkStatus other) { return ordinal()>=other.ordinal(); }
}
class Heightmap {
    enum Types {WORLD_SURFACE_WG,OCEAN_FLOOR_WG}
    static void primeHeightmaps(ChunkAccess c, EnumSet<Types> types) { c.primes++; }
}
class BlockPos {
    static class MutableBlockPos {
        int x,y,z;
        MutableBlockPos set(int x,int y,int z) { this.x=x; this.y=y; this.z=z; return this; }
    }
}
enum Blocks {
    WATER,LAVA,GRAVEL,ICE,PACKED_ICE,BLUE_ICE,SNOW,POWDER_SNOW,AIR,STONE,OWNED;
    final BlockState state=new BlockState(this);
    BlockState defaultBlockState() { return state; }
}
record BlockState(Blocks block) {
    boolean is(Blocks other) { return block==other; }
    boolean isAir() { return block==Blocks.AIR; }
}
class ContinentNaturalSurface {
    static boolean ground(BlockState b) { return b.is(Blocks.STONE)||b.is(Blocks.GRAVEL); }
}
class ChunkAccess {
    final int x,z,top;
    final BlockState[] state;
    long hash;
    int primes,marks,writes;
    ChunkAccess(int x,int z,int top) {
        this.x=x; this.z=z; this.top=top;
        state=new BlockState[256*(top+64)];
    }
    ChunkAccess getPos() { return this; }
    int getMinBlockX() { return x; }
    int getMinBlockZ() { return z; }
    int getMinBuildHeight() { return -64; }
    int getMaxBuildHeight() { return top; }
    ChunkStatus getStatus() { return ChunkStatus.CARVERS; }
    int at(BlockPos.MutableBlockPos p) {
        if ((p.x&~15)!=x || (p.z&~15)!=z || p.y< -64 || p.y>=top) throw new AssertionError("out of chunk");
        return (p.y+64)*256+(p.z-z)*16+p.x-x;
    }
    BlockState getBlockState(BlockPos.MutableBlockPos p) {
        int i=at(p);
        if (state[i]!=null) return state[i];
        return (i%37==0 ? Blocks.OWNED : i%27==0 ? Blocks.WATER : i%11==0 ? Blocks.LAVA :
                i%3==0 ? Blocks.STONE : Blocks.AIR).state;
    }
    void setBlockState(BlockPos.MutableBlockPos p, BlockState value, boolean flag) {
        int i=at(p);
        if (getBlockState(p).is(Blocks.OWNED)) throw new AssertionError("overwritten structure");
        state[i]=value;
        hash=hash*31+i*17+value.block().ordinal();
        writes++;
    }
    void markPosForPostprocessing(BlockPos.MutableBlockPos p) { hash=hash*31-at(p); marks++; }
    void reset() { hash=0; marks=writes=primes=0; Arrays.fill(state,null); }
}
class ProtoChunk extends ChunkAccess {
    final CarvingMask mask=new CarvingMask();
    ProtoChunk(int x,int z,int top) { super(x,z,top); }
    CarvingMask getOrCreateCarvingMask(GenerationStep.Carving step) { return mask; }
}
