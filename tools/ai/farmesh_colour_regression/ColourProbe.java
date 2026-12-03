package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.*;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

/** Calls complete, unmodified production classes compiled by run.py. No replacement pixel/depth algorithm. */
public final class ColourProbe {
    static final int SIDE=DhGroundColours.SIDE, SAMPLES=SIDE*SIDE;
    static final Registry<Biome> BIOMES=biomes();
    static final Map<Integer,DhGroundLook> LOOKS=new ConcurrentHashMap<>();
    static final int[][] ESCAPES=new int[64][];
    static volatile long blackhole;
    static final java.util.concurrent.atomic.AtomicLong checks=new java.util.concurrent.atomic.AtomicLong();
    static long pixelComparisons, retainedChecks, threadCalls, recoveries;

    static void check(boolean ok,String reason) { checks.incrementAndGet(); if(!ok) throw new AssertionError(reason); }
    static void same(int[] a,int[] b,String reason) {
        check(a.length==2*SAMPLES && b.length==2*SAMPLES,reason+" length");
        for(int i=0;i<a.length;i++) if(a[i]!=b[i]) throw new AssertionError(reason+" pixel "+i+": "+a[i]+" != "+b[i]);
        pixelComparisons+=a.length;
    }
    static Registry<Biome> biomes() {
        Registry<Biome> r=new Registry<>();
        String[][] tags={{},{"forest"},{"taiga"},{"jungle"},{"beach"},{"desert"},{"badlands"},{"peak"},{"ocean"},{"river"},{"forest"},{}};
        for(int i=0;i<tags.length;i++) r.add(i,new Biome(i==2||i==8||i==10?-0.2f:0.2f+i*.13f,0x3F76E4-i*701,0x79C05A+i*937,0x419B28+i*613),(Object[])tags[i]);
        return r;
    }
    static short height(Random r,int mode,int k) {
        return switch(mode) {
            case 0 -> (short)(80+r.nextInt(70));
            case 1 -> (short)(15+r.nextInt(35));
            case 2 -> (short)(40+r.nextInt(50));
            case 3 -> (short)110;
            case 4 -> (short)(k%23==0?12:105);
            case 5 -> k%4==0?DhGroundTile.NONE:(short)(30+r.nextInt(100));
            case 6 -> (short)(k%2==0?Short.MAX_VALUE:Short.MIN_VALUE+1);
            default -> (short)(-30+r.nextInt(240));
        };
    }
    static DhGroundTile tile(long seed,int tier,int mode,int coord) {
        Random r=new Random(seed);
        short[] h=new short[DhGroundTile.LATTICE*DhGroundTile.LATTICE], b=new short[DhGroundTile.N*DhGroundTile.N];
        short[] corners=(seed&1)==0?new short[DhGroundTile.CORNERS*DhGroundTile.CORNERS]:null;
        for(int i=0;i<h.length;i++) h[i]=height(r,mode,i);
        for(int i=0;i<b.length;i++) b[i]=(short)(r.nextInt(14)-1);
        if(corners!=null) for(int i=0;i<corners.length;i++) corners[i]=height(r,mode,i);
        short[] palette=mode==7?null:new short[]{0,1,2,3,4,5,6,7,8,9,10,11,-1,300};
        byte[] c=mode==7?null:new byte[SAMPLES];
        int[] truth=mode==7||seed%3==0?null:new int[SAMPLES];
        for(int i=0;c!=null&&i<c.length;i++) {
            int kind=mode==0?r.nextInt(4):(mode==1||mode==3||mode==4?4+r.nextInt(4):r.nextInt(8));
            c[i]=DhGroundColours.code(i%29==0?31:r.nextInt(palette.length),kind);
            if(truth!=null) truth[i]=switch(i%11) {
                case 1 -> DhGroundTile.TRUTH_LEAVES;
                case 2 -> DhGroundTile.TRUTH_RGB|net.minecraft.world.level.material.MapColor.WATER.col;
                case 3,4 -> DhGroundTile.TRUTH_RGB|r.nextInt(1<<24);
                default -> 0;
            };
        }
        return new DhGroundTile(tier,coord,~coord,(short)63,(short)-64,h,b,palette,c,truth,corners);
    }
    static int[] pixels(DhGroundTile t) { return DhGroundMeshColours.pixels(t,BIOMES,LOOKS); }
    static List<DhGroundTile> cases() {
        List<DhGroundTile> out=new ArrayList<>();
        int[] coords={0,-1,469000,-469000,Integer.MIN_VALUE,Integer.MAX_VALUE,536870911,-536870912};
        for(int tier=0;tier<DhGroundTile.TIERS;tier++) for(int mode=0;mode<8;mode++) out.add(tile(0xC0110A+17L*tier+mode,tier,mode,coords[mode]));
        Random r=new Random(0x5EEDC011);
        for(int i=0;i<16;i++) out.add(tile(r.nextLong(),r.nextInt(DhGroundTile.TIERS),r.nextInt(8),r.nextInt()));
        return out;
    }
    static void write(DataOutputStream out,int[] values) throws IOException {
        out.writeInt(values.length); for(int v:values) out.writeInt(v);
    }
    static Object[] scratch() throws Exception {
        Class<?> c;
        try { c=Class.forName("com.yourname.radaraddon.dhground.client.DhGroundColourScratch"); }
        catch(ClassNotFoundException e) { return null; }
        Method m=c.getDeclaredMethod("get"); m.setAccessible(true); Object s=m.invoke(null);
        Object[] a=new Object[5]; a[0]=s;
        String[] names={"depth","bedDepth","near","isWater"};
        for(int i=0;i<names.length;i++) { Field f=c.getDeclaredField(names[i]); f.setAccessible(true); a[i+1]=f.get(s); check(Array.getLength(a[i+1])==SAMPLES,"fixed scratch length"); }
        for(Field f:c.getDeclaredFields()) if(!Modifier.isStatic(f.getModifiers())) check(f.getType()==double[].class||f.getType()==boolean[].class,"scratch retains only primitive arrays");
        return a;
    }
    static void poison(Object[] s) {
        if(s==null)return;
        for(int i=1;i<4;i++) Arrays.fill((double[])s[i],Double.NaN);
        Arrays.fill((boolean[])s[4],true);
    }
    static void concurrent(List<DhGroundTile> tiles,List<int[]> expected) throws Exception {
        int n=3, rounds=24;
        ExecutorService pool=Executors.newFixedThreadPool(n);
        CyclicBarrier barrier=new CyclicBarrier(n);
        Object[][] states=new Object[n][];
        List<Future<Long>> futures=new ArrayList<>();
        try {
            for(int th=0;th<n;th++) { final int who=th; futures.add(pool.submit(()->{
                Object[] s=scratch(); states[who]=s;
                List<int[]> retained=new ArrayList<>(), originals=new ArrayList<>();
                long compared=0;
                for(int j=0;j<rounds;j++) {
                    int ix=(who*17+j*7)%tiles.size();
                    poison(s); barrier.await(10,TimeUnit.SECONDS);
                    int[] got=pixels(tiles.get(ix));
                    // Thread-local counters below; shared counters never participate in assertions.
                    if(!Arrays.equals(got,expected.get(ix))) throw new AssertionError("thread "+who+" case "+ix);
                    if(got.length!=2*SAMPLES) throw new AssertionError("thread output length");
                    for(int[] old:retained) if(old==got) throw new AssertionError("output reused across worker calls");
                    retained.add(got); originals.add(got.clone()); compared+=got.length;
                    if(s!=null&&scratch()[0]!=s[0]) throw new AssertionError("scratch not stable within thread");
                }
                for(int j=0;j<retained.size();j++) if(!Arrays.equals(retained.get(j),originals.get(j))) throw new AssertionError("retained worker output mutated");
                return compared;
            })); }
            for(Future<Long> f:futures) pixelComparisons+=f.get(120,TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); check(pool.awaitTermination(10,TimeUnit.SECONDS),"workers stopped"); }
        threadCalls+=n*rounds; retainedChecks+=n*rounds;
        if(states[0]!=null) for(int a=0;a<n;a++) for(int b=a+1;b<n;b++) for(int k=0;k<5;k++) check(states[a][k]!=states[b][k],"scratch isolated between threads");
    }
    static class InjectedFailure extends RuntimeException {}
    static void recovery(DhGroundTile good,int[] expected,DataOutputStream out) throws Exception {
        for(int stage=0;stage<3;stage++) {
            DhGroundTile bad=tile(0xFA11L+stage,2,4,12);
            try {
                if(stage<2) {
                    Field f=DhGroundTile.class.getDeclaredField(stage==0?"heights":"colours"); f.setAccessible(true);
                    f.set(bad,stage==0?new short[27]:new byte[527]);
                    pixels(bad);
                } else {
                    Map<Integer,DhGroundLook> failing=new HashMap<>() {
                        int calls;
                        @Override public DhGroundLook computeIfAbsent(Integer key,Function<? super Integer,? extends DhGroundLook> fn) {
                            if(++calls==777) throw new InjectedFailure(); return LOOKS.computeIfAbsent(key,fn);
                        }
                    };
                    DhGroundMeshColours.pixels(bad,BIOMES,failing);
                }
                throw new AssertionError("injection failed "+stage);
            } catch(ArrayIndexOutOfBoundsException|InjectedFailure e) {
                check(stage==2?e instanceof InjectedFailure:e instanceof ArrayIndexOutOfBoundsException,"expected exception type");
            }
            int[] next=pixels(good); same(next,expected,"after exception "+stage); write(out,next); recoveries++;
        }
    }
    static void depths(DataOutputStream out) throws Exception {
        double[] golden={0,8,0,0,12345}; boolean[] wet={true,true,true,true,false};
        DhGroundMeshColours.depthKnown(golden,wet,2,0);
        check(Arrays.equals(golden,new double[]{8,8,8,8,12345}),"depth median and tail golden");
        double[] one={0,999}; DhGroundMeshColours.depthKnown(one,new boolean[]{true,false},1,0);
        check(one[0]==3&&one[1]==999,"side one fallback golden");
        Random r=new Random(0xDEB7);
        int[] sizes={0,1,2,3,7,16,31,32,33,64};
        for(int side:sizes) for(int mode=0;mode<8;mode++) {
            int count=side*side; double[] d=new double[count+9]; boolean[] water=new boolean[count+9];
            for(int k=0;k<count;k++) {
                water[k]=mode!=0&&(mode==1||mode==2||r.nextBoolean());
                d[k]=mode==1?0:mode==2?(k==count-1?7:0):switch(r.nextInt(8)) { case 0,1 -> 0; case 2 -> -0.0; case 3 -> -3.5; case 4 -> Double.NaN; case 5 -> Double.POSITIVE_INFINITY; default -> r.nextDouble()*50; };
            }
            Arrays.fill(d,count,d.length,12345.25); Arrays.fill(water,count,water.length,true);
            boolean[] waterCopy=water.clone();
            DhGroundMeshColours.depthKnown(d,water,side,mode);
            check(Arrays.equals(water,waterCopy),"depthKnown water mask unchanged");
            for(int k=count;k<d.length;k++) check(d[k]==12345.25,"arbitrary side tail unchanged");
            out.writeInt(d.length); for(double v:d) out.writeLong(Double.doubleToRawLongBits(v));
        }
    }
    static void functional(Path target) throws Exception {
        List<DhGroundTile> tiles=cases();
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(target)))) {
            for(boolean art:new boolean[]{false,true}) for(boolean curve:new boolean[]{false,true}) {
                DhGroundConfig.art=art; DhGroundMeshMath.curved=curve;
                List<int[]> values=new ArrayList<>(), originals=new ArrayList<>();
                Set<int[]> unique=Collections.newSetFromMap(new IdentityHashMap<>());
                for(DhGroundTile t:tiles) {
                    poison(scratch()); int[] got=pixels(t);
                    check(got.length==2*SAMPLES,"full output length"); check(unique.add(got),"fresh output identity");
                    values.add(got); originals.add(got.clone()); write(out,got);
                }
                concurrent(tiles,values); recovery(tiles.get(3),values.get(3),out);
                for(int i=tiles.size()-1;i>=0;i--) same(pixels(tiles.get(i)),values.get(i),"different tile succession "+i);
                for(int i=0;i<values.size();i++) { same(values.get(i),originals.get(i),"delayed retained output "+i); retainedChecks++; }
            }
            depths(out);
            long unknown=0,guessed=0;
            for(int tier=0;tier<DhGroundTile.TIERS;tier++) {
                out.writeLong(DhGroundMeshColours.WATER_TEXELS.get(tier));
                out.writeLong(DhGroundMeshColours.UNKNOWN_TEXELS.get(tier));
                out.writeLong(DhGroundMeshColours.GUESSED_TEXELS.get(tier));
                unknown+=DhGroundMeshColours.UNKNOWN_TEXELS.get(tier); guessed+=DhGroundMeshColours.GUESSED_TEXELS.get(tier);
            }
            check(unknown>0&&guessed>0,"unknown and fallback depth paths executed");
        }
        System.out.printf(Locale.ROOT,"{\"kind\":\"functional\",\"serial_cases\":%d,\"thread_calls\":%d,\"pixel_comparisons\":%d,\"retained_output_checks\":%d,\"exception_recoveries\":%d,\"depth_cases\":82,\"checks\":%d}%n",tiles.size()*4,threadCalls,pixelComparisons,retainedChecks,recoveries,checks.get());
    }
    static void batch(DhGroundTile t,int count) {
        long sum=blackhole;
        for(int i=0;i<count;i++) { int[] p=pixels(t); ESCAPES[i&63]=p; sum=sum*31+p[(i*13)&(2*SAMPLES-1)]; }
        blackhole=sum;
    }
    static void benchmark() {
        com.sun.management.ThreadMXBean mx=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        check(mx.isThreadAllocatedMemorySupported(),"ThreadMX allocation supported"); mx.setThreadAllocatedMemoryEnabled(true);
        long tid=Thread.currentThread().getId();
        for(int id=-1;id<=300;id++) LOOKS.computeIfAbsent(id,k->DhGroundLook.of(BIOMES,k));
        String[] names={"land","known_water","unknown_water","coarse_art"};
        int[] tiers={0,2,2,8}, modes={0,1,3,2};
        for(int p=0;p<names.length;p++) {
            DhGroundConfig.art=p==3; DhGroundMeshMath.curved=false;
            DhGroundTile t=tile(0xBEEFL+p,tiers[p],modes[p],-469000);
            batch(t,256); // Fixed, identical warm-up per profile and JVM.
            for(int round=0;round<3;round++) {
                int count=256;
                long bytes0=mx.getThreadAllocatedBytes(tid), time0=System.nanoTime();
                batch(t,count);
                long nanos=System.nanoTime()-time0, bytes=mx.getThreadAllocatedBytes(tid)-bytes0;
                System.out.printf(Locale.ROOT,"{\"kind\":\"measurement\",\"profile\":\"%s\",\"round\":%d,\"calls\":%d,\"allocated_bytes\":%d,\"bytes_per_call\":%.4f,\"nanos_per_call\":%.4f,\"observable_checksum\":%d}%n",names[p],round,count,bytes,(double)bytes/count,(double)nanos/count,blackhole);
            }
        }
        check(ESCAPES[0]!=ESCAPES[1],"benchmark output escapes independently");
    }
    public static void main(String[] args) throws Exception {
        check(SIDE==32,"fixture assumes 32x32");
        if(args[0].equals("functional")) functional(Path.of(args[1]));
        else if(args[0].equals("benchmark")) benchmark();
        else throw new IllegalArgumentException(args[0]);
    }
}
