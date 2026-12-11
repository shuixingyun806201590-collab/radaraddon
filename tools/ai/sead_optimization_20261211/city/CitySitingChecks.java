package com.yourname.radaraddon.campaign.city;

import java.util.*;

/** Old/new differential checks of the complete production siting class and its real town selection entry points. */
public final class CitySitingChecks {
    private static long checks, oldScoreReads, newScoreReads, oldTownReads, newTownReads;
    private static long oldMemoQueries, newMemoQueries;
    private static int townResults;
    private static final Map<String, long[]> examples = new LinkedHashMap<>();

    private static abstract class Terrain implements CityTerrain {
        long reads;
        abstract int h(int x, int z);
        abstract boolean w(int x, int z);
        @Override public int ground(int x, int z) { reads++; return h(x, z); }
        @Override public int water(int x, int z) { reads++; return w(x, z) ? h(x, z) + 1 : Integer.MIN_VALUE; }
        @Override public int seaLevel() { return 63; }
        void reset() { reads = 0; }
    }

    private static final class Field extends Terrain {
        final long seed;
        final int wet, shape;
        Field(long seed, int wet, int shape) { this.seed = seed; this.wet = wet; this.shape = shape; }
        long hash(int x, int z) {
            long a = seed ^ ((long)(x >> 3) * 0x9e3779b97f4a7c15L) ^ ((long)(z >> 3) * 0xbf58476d1ce4e5b9L);
            a = (a ^ (a >>> 30)) * 0xbf58476d1ce4e5b9L;
            a = (a ^ (a >>> 27)) * 0x94d049bb133111ebL;
            return a ^ (a >>> 31);
        }
        int h(int x, int z) {
            return switch (shape) {
                case 0 -> 70;
                case 1 -> 64 + (int)Math.round(15 * Math.sin(x / 93.0) + 18 * Math.cos(z / 113.0));
                case 2 -> 80 + (int)Math.floorMod(hash(x, z), 221);
                case 3 -> -40 + Math.floorDiv(x, 73) % 71 + Math.floorDiv(z, 59) % 61;
                default -> (int)Math.floorMod(hash(x, z), 384) - 64;
            };
        }
        boolean w(int x, int z) { return wet > 0 && Math.floorMod(hash(x, z), 100) < wet; }
    }

    private static final class Cells extends Terrain {
        final Set<Long> wet = new HashSet<>();
        int h(int x, int z) { return 70; }
        boolean w(int x, int z) { return wet.contains(key(x,z)); }
        void add(int x, int z) { wet.add(key(x,z)); }
    }

    /** Match CampaignCities.genTerrain's 8-block corner coordinates and separate floor/surface memo entries. */
    private static final class MemoTerrain implements CityTerrain {
        final Field field;
        final Map<Long,Integer> floor = new HashMap<>(), surface = new HashMap<>();
        long queries;
        MemoTerrain(Field field) { this.field=field; }
        int sample(int x,int z,boolean top) {
            long k=key(x>>3,z>>3);Map<Long,Integer> cache=top?surface:floor;
            Integer found=cache.get(k);
            if(found!=null)return found;
            queries++;int sx=x&~7,sz=z&~7;
            int value=field.h(sx,sz)+1+(top&&field.w(sx,sz)?1:0);
            cache.put(k,value);return value;
        }
        public int ground(int x,int z){return sample(x,z,false)-1;}
        public int water(int x,int z){int f=sample(x,z,false),s=sample(x,z,true);return s>f?s-1:Integer.MIN_VALUE;}
        public int seaLevel(){return 63;}
    }
    private static long key(int x, int z) { return ((long)x << 32) ^ (z & 0xffffffffL); }
    private static void require(boolean yes, String what) { checks++; if (!yes) throw new AssertionError(what); }
    private static void same(double before, double after, String what) {
        require(Double.doubleToLongBits(before) == Double.doubleToLongBits(after), what + ": " + before + " != " + after);
    }
    private static void same(int[] before, int[] after, String what) { require(Arrays.equals(before, after), what + ": " + Arrays.toString(before) + " != " + Arrays.toString(after)); }

    private static void score(Terrain t, int x, int z, int radius, String example) {
        t.reset(); double before = CitySitingBefore.score(t,x,z,radius); long old = t.reads;
        t.reset(); double after = CitySiting.score(t,x,z,radius); long now = t.reads;
        same(before,after,"score"); require(now <= old,"score reads increased");
        oldScoreReads += old; newScoreReads += now;
        if (example != null) examples.put(example,new long[]{old,now});
    }
    private static void capital(Terrain t, int x, int z, String example) {
        t.reset(); double before = CitySitingBefore.capitalFit(t,x,z); long old=t.reads;
        t.reset(); double after = CitySiting.capitalFit(t,x,z); long now=t.reads;
        same(before,after,"capitalFit"); require(now<=old,"capital reads increased");
        if(example!=null) examples.put(example,new long[]{old,now});
    }

    private static void boundaries() {
        Cells t=new Cells(); score(t,0,0,120,"all_dry_score");
        // The first row is outer. Seven wet outer cells are accepted; the eighth rejects the site.
        for (int j=-2;j<=2;j++) t.add(-96,j*48);
        t.add(96,-96); t.add(96,-48);
        score(t,0,0,120,"seven_outer_wet"); require(!Double.isNaN(CitySiting.score(t,0,0,120)),"seven wet accepted");
        t.add(-48,-96); score(t,0,0,120,"eight_outer_wet"); require(Double.isNaN(CitySiting.score(t,0,0,120)),"eight wet rejected");
        t=new Cells();t.add(-48,-48);score(t,0,0,120,"one_inner_wet");require(!Double.isNaN(CitySiting.score(t,0,0,120)),"one inner accepted");
        t.add(-48,0);score(t,0,0,120,"two_inner_wet");require(Double.isNaN(CitySiting.score(t,0,0,120)),"two inner rejected");
        t=new Cells();t.add(0,0);score(t,0,0,120,"wet_centre");capital(t,0,0,"wet_capital_centre");
        t=new Cells();int n=0;
        for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++)if(i*i+j*j<=10&&i*i+j*j>2&&n++<10)t.add(i*85,j*85);
        capital(t,0,0,"ten_capital_outer_wet");require(!Double.isNaN(CitySiting.capitalFit(t,0,0)),"ten capital accepted");
        t.add(0,255);capital(t,0,0,"eleven_capital_outer_wet");require(Double.isNaN(CitySiting.capitalFit(t,0,0)),"eleven capital rejected");
        t=new Cells();t.add(-85,0);capital(t,0,0,"capital_inner_wet");require(Double.isNaN(CitySiting.capitalFit(t,0,0)),"capital inner rejected");
    }

    private static void randomScores() {
        Random r=new Random(0x5ead20261211L);
        for(int i=0;i<20000;i++) {
            Field f=new Field(r.nextLong(),i%8*10,i%5);
            int x=r.nextInt(400000)-200000,z=r.nextInt(400000)-200000,rad=1+r.nextInt(401);
            score(f,x,z,rad,null);
            if(i<10000) capital(f,x,z,null);
            if(i<1000) {
                same(CitySitingBefore.radius(f,x,z,rad),CitySiting.radius(f,x,z,rad),"radius");
                same(CitySitingBefore.gentlestWay(f,x,z,rad),CitySiting.gentlestWay(f,x,z,rad),"gentlestWay API");
                same(CitySitingBefore.townEntry(f,x,z,rad,0.32),CitySiting.townEntry(f,x,z,rad,0.32),"townEntry");
            }
        }
    }

    private static void townSelections() {
        double[][] zx={{-3000,3000,3000,-3000},{5000,11000,11000,5000}};
        double[][] zz={{-3000,-3000,3000,3000},{-3000,-3000,3000,3000}};
        List<List<double[]>> avoid=List.of(List.of(new double[]{1800,1200,90}),List.of());
        for(int i=0;i<240;i++) {
            int px=(i%3==0?7500:0)+(i%7-3)*23,pz=(i%5-2)*31;
            Field f=new Field(i*94516431L,i%5*4,i%4);
            CityParams p=new CityParams();p.mutation=i%11==0?CityParams.MUT_TOWN_ANYWHERE:0;
            List<int[]> towns=i%4==0?List.of(new int[]{2000,-2000,120,1,0,0},new int[]{-2000,1800,130,2,1,0}):List.of();
            f.reset();int[] before=CitySitingBefore.townSite(f,p,px,pz,zx,zz,avoid,towns,120);long old=f.reads;
            f.reset();int[] after=CitySiting.townSite(f,p,px,pz,zx,zz,avoid,towns,120);long now=f.reads;
            same(before,after,"townSite seed "+i);require(now<=old,"town reads increased");
            oldTownReads+=old;newTownReads+=now;if(after!=null)townResults++;
            if(i==0) examples.put("flat_town_selection",new long[]{old,now});
            List<int[]> players=List.of(new int[]{px,pz},new int[]{8000,0});
            same(CitySitingBefore.townFor(f,p,px,pz,zx,zz,avoid,towns,players,1+i%3,120),CitySiting.townFor(f,p,px,pz,zx,zz,avoid,towns,players,1+i%3,120),"townFor quota/replacement "+i);
            same(CitySitingBefore.pick(f,zx[0],zz[0],avoid.get(0),120,192,i,false),CitySiting.pick(f,zx[0],zz[0],avoid.get(0),120,192,i,false),"pick order "+i);
        }
    }

    private static void directionMasks() throws Exception {
        java.lang.reflect.Method method=null;
        try{method=CitySiting.class.getDeclaredMethod("hasDryWay",CityTerrain.class,int.class,int.class,int.class);method.setAccessible(true);}
        catch(NoSuchMethodException beforeVersion){ /* Before version uses the unchanged public minimum calculation. */ }
        for(int mask=0;mask<256;mask++) {
            Cells t=new Cells();
            for(int k=0;k<8;k++)if((mask&(1<<k))!=0) {double a=k*Math.PI/4;t.add((int)Math.round(20*Math.cos(a)),(int)Math.round(20*Math.sin(a)));}
            t.reset();boolean old=CitySitingBefore.gentlestWay(t,0,0,60)<Double.POSITIVE_INFINITY;long before=t.reads;
            t.reset();boolean now=method!=null?(boolean)method.invoke(null,t,0,0,60):CitySiting.gentlestWay(t,0,0,60)<Double.POSITIVE_INFINITY;long after=t.reads;
            require(old==now,"approach existence mask "+mask);require(after<=before,"approach reads increased");
            if(mask==0){examples.put("all_dry_approach",new long[]{before,after});require(after*8==before,"dry approach does one of eight rays");}
            if(mask==255)examples.put("all_blocked_approaches",new long[]{before,after});
        }
    }

    private static void memoSelections() {
        double[][] zx={{-2500,2500,2500,-2500}},zz={{-2500,-2500,2500,2500}};
        for(int i=0;i<100;i++) {
            Field f=new Field(i*32184379L,i%5*6,i%4);
            MemoTerrain before=new MemoTerrain(f),after=new MemoTerrain(f);
            CityParams p=new CityParams();int px=i%7*19-57,pz=i%11*31-155;
            same(CitySitingBefore.townSite(before,p,px,pz,zx,zz,List.of(List.of()),List.of(),120),CitySiting.townSite(after,p,px,pz,zx,zz,List.of(List.of()),List.of(),120),"memo town "+i);
            require(after.queries<=before.queries,"memo queries increased");
            oldMemoQueries+=before.queries;newMemoQueries+=after.queries;
        }
        require(newMemoQueries<oldMemoQueries,"memo queries did not drop");
    }

    public static void main(String[] args) throws Exception {
        boundaries();randomScores();townSelections();directionMasks();memoSelections();
        require(newScoreReads<oldScoreReads,"score workload did not drop");
        require(newTownReads<oldTownReads,"town workload did not drop");
        require(townResults>0,"no accepted towns tested");
        StringBuilder out=new StringBuilder("{\"status\":\"PASS\",\"assertions\":").append(checks)
            .append(",\"score_cases\":20000,\"capital_cases\":10000,\"town_cases\":240,\"approach_masks\":256,\"accepted_towns\":").append(townResults)
            .append(",\"score_reads\":{\"before\":").append(oldScoreReads).append(",\"after\":").append(newScoreReads)
            .append("},\"town_reads\":{\"before\":").append(oldTownReads).append(",\"after\":").append(newTownReads)
            .append("},\"memo_height_queries_100_towns\":{\"before\":").append(oldMemoQueries).append(",\"after\":").append(newMemoQueries).append("},\"examples\":{");
        boolean first=true;for(var e:examples.entrySet()){if(!first)out.append(',');first=false;out.append('"').append(e.getKey()).append("\":{\"before\":").append(e.getValue()[0]).append(",\"after\":").append(e.getValue()[1]).append('}');}
        System.out.println(out.append("}}"));
    }
}
