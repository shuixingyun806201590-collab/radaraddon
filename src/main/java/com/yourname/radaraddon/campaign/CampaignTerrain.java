package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

/** Bounded terrain probes. Never generate/load a chunk to scan it. */
public final class CampaignTerrain {
    private CampaignTerrain(){}
    // Operator drills may run inside the kilometre-scale campaign exclusion, never
    // on the spawn itself, player beds or reserved strike/shipyard terrain.
    static boolean drillProtected(ServerLevel l,int x,int z){
        var spawn=l.getSharedSpawnPos();
        if(Math.hypot(spawn.getX()-x,spawn.getZ()-z)<24)return true;
        for(var player:l.getServer().getPlayerList().getPlayers()){
            var bed=player.getRespawnPosition();
            if(player.getRespawnDimension()==l.dimension() && bed!=null && Math.hypot(bed.getX()-x,bed.getZ()-z)<20)return true;
        }
        return com.yourname.radaraddon.strike.StrikeZoneOps.blocked(l,x,z);
    }
    public static boolean protectedArea(ServerLevel l,double x,double z){
        var spawn=l.getSharedSpawnPos();if(Math.hypot(spawn.getX()-x,spawn.getZ()-z)<3000)return true;
        for(var p:l.getServer().getPlayerList().getPlayers()){var bed=p.getRespawnPosition();if(p.getRespawnDimension()==l.dimension()&&bed!=null&&Math.hypot(bed.getX()-x,bed.getZ()-z)<2000)return true;}
        return com.yourname.radaraddon.strike.StrikeZoneOps.blocked(l,x,z);
    }
    /** 岸舰阵地选址：2500 格内任一方向有开阔海面（生成器噪声判定，不加载区块）。 */
    public static final double COAST_REACH=2500;
    /** 前方 0..600 格（每 120 格一点）最高地表，水面按海平面：已加载区块读高度图，未加载读生成器噪声。岸舰导弹巡航高度用。 */
    public static double floorAhead(ServerLevel l,Vec3 pos,Vec3 toward){
        Vec3 flat=new Vec3(toward.x,0,toward.z);flat=flat.lengthSqr()<1e-6?new Vec3(1,0,0):flat.normalize();double best=l.getSeaLevel();
        for(int k=0;k<=15;k++)best=Math.max(best,surface(l,(int)Math.floor(pos.x+flat.x*k*40),(int)Math.floor(pos.z+flat.z*k*40))); // 40-block steps: narrow ridges no longer slip between samples
        return best;
    }
    /** 前方 600 格内的区块是否都已加载（已加载才能贴海飞；未加载段抬高巡航）。 */
    public static boolean loadedAhead(ServerLevel l,Vec3 pos,Vec3 toward){
        Vec3 flat=new Vec3(toward.x,0,toward.z);flat=flat.lengthSqr()<1e-6?new Vec3(1,0,0):flat.normalize();
        for(int k=0;k<=600;k+=16){int x=(int)Math.floor(pos.x+flat.x*k),z=(int)Math.floor(pos.z+flat.z*k);if(l.getChunkSource().getChunkNow(x>>4,z>>4)==null)return false;}
        return true;
    }
    static int surface(ServerLevel l,int x,int z){
        var c=l.getChunkSource().getChunkNow(x>>4,z>>4);if(c!=null)return c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
        return airHeight(l,x,z); // spark 10-19: per-block probes along a 58 b/tick missile path missed the memo every call (3% of the tick); 32-block cells repeat
    }
    /**
     * CAMP-PERF: up to 96 generator columns a call, and site searches ask it at random places (pickSite, a failed node's relocation
     * every minute): answered once per COAST_CELL cell, at the cell's middle (the reach is 2500; the middle is at most 90 off).
     */
    public static boolean nearSea(ServerLevel l,double x,double z){
        int cx=Math.floorDiv((int)Math.floor(x),COAST_CELL),cz=Math.floorDiv((int)Math.floor(z),COAST_CELL);long key=((long)cx<<32)^(cz&0xffffffffL);
        java.util.Map<Long,Boolean> memo=NEAR_SEA.computeIfAbsent(l,k->new java.util.HashMap<>());
        Boolean hit=memo.get(key);if(hit!=null)return hit;
        boolean v=nearSeaAt(l,cx*COAST_CELL+COAST_CELL/2d,cz*COAST_CELL+COAST_CELL/2d);
        if(memo.size()>=NEAR_SEA_LIMIT)memo.clear();memo.put(key,v);return v;
    }
    static final int COAST_CELL=128,NEAR_SEA_LIMIT=50_000;
    private static final java.util.Map<ServerLevel,java.util.Map<Long,Boolean>> NEAR_SEA=new java.util.IdentityHashMap<>();
    private static boolean nearSeaAt(ServerLevel l,double x,double z){
        for(double r:new double[]{600,1200,1800,COAST_REACH})for(int i=0;i<12;i++){double a=i*Math.PI/6;double sx=x+Math.cos(a)*r,sz=z+Math.sin(a)*r;
            if(deepWater(l,sx,sz,6)&&deepWater(l,sx+Math.cos(a)*80,sz+Math.sin(a)*80,6))return true;} // real sea, not a pond/river/marsh
        return false;
    }
    public static boolean clearStep(ServerLevel l,CampaignUnit u,Vec3 p){
        BlockPos b=BlockPos.containing(p);var c=l.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4);
        if(u.kind==CampaignKind.SHIP){
            boolean loaded=true;
            for(int x=-10;x<=10&&loaded;x+=5)for(int z=-34;z<=34;z+=4){BlockPos test=new BlockPos(b.getX()+x,l.getSeaLevel()-2,b.getZ()+z);var water=l.getChunkSource().getChunkNow(test.getX()>>4,test.getZ()>>4);if(water==null){loaded=false;break;}if(!water.getFluidState(test).is(net.minecraft.tags.FluidTags.WATER))return false;}
            if(loaded)return true;
            // Far from players (chunks unloaded) the ship used to stand still forever: check deep water ahead on the generator, once a second.
            long now=l.getGameTime();if(now-u.seaCheckAt<20)return u.seaOk;u.seaCheckAt=now;
            Vec3 ahead=u.vel.lengthSqr()<1e-6?p:p.add(new Vec3(u.vel.x,0,u.vel.z).normalize().scale(40));
            // spark 10-22: on the 4-block memo grid every probe of a moving ship was a fresh noise column; on 32-block cells today's 'ahead'
            // probe is tomorrow's 'here' (about 4x fewer generator probes, deep open sea is wider than a cell anyway).
            u.seaOk=deepWater(l,seaCell(p.x),seaCell(p.z),SHIP_DEPTH)&&deepWater(l,seaCell(ahead.x),seaCell(ahead.z),SHIP_DEPTH);return u.seaOk;
        }
        if(c!=null){double floor=c.getHeight(Heightmap.Types.WORLD_SURFACE,b.getX()&15,b.getZ()&15)+24;if(p.y<=floor){u.vel=new Vec3(u.vel.x*.9,Math.max(8,u.vel.y),u.vel.z*.9);u.pos=u.pos.add(0,.4,0);return false;}return true;}
        if(p.y>l.getMaxBuildHeight()+48)return true; // above any possible terrain: no generator probe (spark 10-22)
        // High altitude patrols may use cached generator heights; this is not a weapon collision verdict.
        var sample=com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.lookup(l,b.getX()>>4,b.getZ()>>4);
        double ceiling;
        if(sample!=null)ceiling=sample.maxHeight();
        else{
            // No cached height yet (busy/unsupported service): the aircraft used to wait in place forever (terrain_wait). Probe the generator once a second instead.
            com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.offer(l,b.getX()>>4,b.getZ()>>4);
            // spark 10-19: one probe pair per aircraft per second was 12% of the server tick (each probe builds a noise chunk). Now every 5 s, on a
            // 32-block grid (patrol loops reuse the memo), covering the whole path to the next probe, and only while this tick's probe budget lasts.
            long now=l.getGameTime();
            if(now-u.seaCheckAt>=AIR_PROBE_TICKS){
                // spark rQynPgudQC: these generator probes were still 3 % of the server tick. The path heights now come from the async
                // height service: this probe reads what the last one queued (the path one interval further on) and queues the next stretch.
                // The generator is probed on the server thread only when nothing along the path is cached yet, within the tick's budget.
                Vec3 flat=new Vec3(u.vel.x,0,u.vel.z);flat=flat.lengthSqr()<1e-6?Vec3.ZERO:flat.normalize();double reach=u.kind.speed*AIR_PROBE_TICKS/20d+60;
                int top=Integer.MIN_VALUE;
                for(int k=0;k<=3;k++){double x=p.x+flat.x*reach*k/3,z=p.z+flat.z*reach*k/3;
                    var cached=com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.lookup(l,Mth.floor(x)>>4,Mth.floor(z)>>4);
                    if(cached!=null)top=Math.max(top,cached.maxHeight());else com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.offer(l,Mth.floor(x)>>4,Mth.floor(z)>>4);
                    com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.offer(l,Mth.floor(x+flat.x*reach)>>4,Mth.floor(z+flat.z*reach)>>4);}
                if(top==Integer.MIN_VALUE&&probeBudget(now)&&CampaignBudget.room())top=airHeight(l,p.x,p.z); // a noise probe builds a noise chunk: not past this tick's budget (hitch 10-25)
                else if(top==Integer.MIN_VALUE)offerAir(l,p.x,p.z); // PERF-2b: deferred, the worker builds that column meanwhile
                if(top!=Integer.MIN_VALUE){u.seaCheckAt=now;u.airFloor=top;offerAir(l,p.x+flat.x*(reach-60),p.z+flat.z*(reach-60));}} // PERF-2b: where it will be at the next probe
            ceiling=u.airFloor;
        }
        if(p.y<=ceiling+48){u.vel=new Vec3(u.vel.x*.9,Math.max(8,u.vel.y),u.vel.z*.9);u.pos=u.pos.add(0,.4,0);return false;}return true;
    }
    /**
     * Generator height (including TERR-2's predicted river water for surface queries), memoised on a 4-block grid: heights
     * never change for a world, and the campaign asks for the same
     * columns over and over (cruise floors, coast/dry/deep-water checks, virtual aircraft). Cleared on level unload.
     */
    static int genHeight(ServerLevel l,int x,int z,Heightmap.Types type){
        long key=memoKey(x,z,type);
        CampaignHeightMemo memo=GEN_CACHE.get(l);if(memo==null){memo=new CampaignHeightMemo(GEN_CACHE_LIMIT);GEN_CACHE.put(l,memo);}
        int hit=memo.get(key);if(hit!=CampaignHeightMemo.ABSENT)return hit;
        chargeProbe(l);
        // PERF-2b (spark 11-03, 1.51 %): a surface column the worker built ahead (checked, identical) instead of building it here; same charge, same memo
        int h=type==Heightmap.Types.WORLD_SURFACE_WG?com.yourname.radaraddon.ai.ship.AirHeightAhead.surface(l,x,z):generator(l,x,z,type);
        if(type==Heightmap.Types.WORLD_SURFACE_WG)h=riverSurface(l,x,z,h);
        memo.put(key,h);return h;
    }
    /**
     * PERF-2b: the airHeight cell centre of (x, z) offered to the worker, unless genHeight's memo already holds it (a peek: no hit or
     * miss counted, nothing moved between generations). Worker side only: nothing the campaign sees changes.
     */
    static void offerAir(ServerLevel l,double x,double z){
        int cx=Math.floorDiv((int)Math.floor(x),AIR_CELL)*AIR_CELL+AIR_CELL/2,cz=Math.floorDiv((int)Math.floor(z),AIR_CELL)*AIR_CELL+AIR_CELL/2;
        CampaignHeightMemo memo=GEN_CACHE.get(l);
        if(memo!=null&&memo.contains(memoKey(cx,cz,Heightmap.Types.WORLD_SURFACE_WG)))return;
        com.yourname.radaraddon.ai.ship.AirHeightAhead.offer(l,cx,cz);
    }
    static long memoKey(int x,int z,Heightmap.Types type){return (((long)(x>>2))<<32)^((z>>2)&0xffffffffL)^((long)type.ordinal()<<60);}
    /**
     * PERF2-T (spark 10-30, genHeight 3.7 % of the server thread): one memo per world (it was one map for every dimension), two
     * generations of GEN_CACHE_LIMIT keys instead of a boxed map cleared whole at 200 000 (CampaignHeightMemo). The ship chart's probes
     * no longer pass through it (ShipDepthBook keeps them; they never hit here and pushed the aircraft and road keys out).
     */
    private static final java.util.Map<ServerLevel,CampaignHeightMemo> GEN_CACHE=new java.util.IdentityHashMap<>();static final int GEN_CACHE_LIMIT=100_000;
    static void clearCache(ServerLevel l){GEN_CACHE.remove(l);NEAR_SEA.remove(l);}
    /** One generator probe of this tick's shared count (aircraft defer theirs past PROBES_PER_TICK); the ship chart charges its probes here too. */
    public static void chargeProbe(ServerLevel l){long now=l.getGameTime();if(now!=probeTick){probeTick=now;probes=0;}probes++;}
    /** Ship chart (ShipDepthBook): the generator sea floor at (x, z), unmemoised and uncharged (the book keeps and charges it). */
    public static double seaFloorGen(ServerLevel l,int x,int z){return generator(l,x,z,Heightmap.Types.OCEAN_FLOOR_WG);}
    /** AirHeightAhead (PERF-2b): the live generator surface (WORLD_SURFACE_WG) at (x, z), unmemoised and uncharged (genHeight does both). */
    public static int surfaceGen(ServerLevel l,int x,int z){return generator(l,x,z,Heightmap.Types.WORLD_SURFACE_WG);}
    /** CITY-21: the generator's height at (x, z), unmemoised and uncharged (the capital search on the planner's thread keeps its own memo). */
    static int genRaw(ServerLevel l,int x,int z,Heightmap.Types type){
        var terrain=com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(l.getServer(),l.getSeed());
        if(l.dimension()==net.minecraft.world.level.Level.OVERWORLD&&terrain==null)
            throw new IllegalStateException("campaign terrain world is not ready or has closed");
        try(var scope=terrain==null?null:com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.bind(terrain)){
            int height=generator(l,x,z,type);
            if(type==Heightmap.Types.WORLD_SURFACE_WG)height=riverSurface(l,x,z,height);
            if(terrain!=null&&!terrain.isCurrent())throw new IllegalStateException("campaign terrain world changed during probe");
            return height;
        }
    }

    /** A feature's water is absent from noise columns; use only this overworld's completed terrain inputs. */
    private static int riverSurface(ServerLevel l,int x,int z,int height){
        if(l.dimension()!=net.minecraft.world.level.Level.OVERWORLD)return height;
        var terrain=com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(l.getServer(),l.getSeed());
        if(terrain==null||terrain.table()==null||terrain.table().distance(x,z)>com.yourname.radaraddon.worldgen.continent.ContinentRegion.INNER)return height;
        return com.yourname.radaraddon.worldgen.continent.ContinentSurface.height(terrain.guide(),x,z,height);
    }
    private static int generator(ServerLevel l,int x,int z,Heightmap.Types type){
        if(!l.getServer().isSameThread())return l.getChunkSource().getGenerator().getBaseHeight(x,z,type,l,l.getChunkSource().randomState());
        // CAMP-PERF: timed by caller on the server thread; a line in the log a minute when it took more than a second (CampaignGenClock)
        long t0=System.nanoTime();int h=l.getChunkSource().getGenerator().getBaseHeight(x,z,type,l,l.getChunkSource().randomState());long t1=System.nanoTime();
        String line=CLOCK.add(t1,l.getGameTime(),t1-t0,CampaignGenClock.caller());
        if(line!=null)com.yourname.radaraddon.RadarAddonMod.LOGGER.info(line);
        return h;
    }
    private static final CampaignGenClock CLOCK=new CampaignGenClock();
    /**
     * CAMP-PERF B (spark 11-23: 98 % of the generator's server-thread time was the road planner's fallback terrain asking floor and
     * surface apart, two noise columns per place): both heights from one noise column, the first block from the top matching each
     * heightmap's predicate, +1 (getBaseHeight's rule; the same as CampaignRoadNoise.column). Memoised with genHeight's keys.
     */
    static int[] genColumn(ServerLevel l,int x,int z){
        CampaignHeightMemo memo=GEN_CACHE.get(l);if(memo==null){memo=new CampaignHeightMemo(GEN_CACHE_LIMIT);GEN_CACHE.put(l,memo);}
        long kf=memoKey(x,z,Heightmap.Types.OCEAN_FLOOR_WG),ks=memoKey(x,z,Heightmap.Types.WORLD_SURFACE_WG);
        int f=memo.get(kf),s=memo.get(ks);if(f!=CampaignHeightMemo.ABSENT&&s!=CampaignHeightMemo.ABSENT)return new int[]{f,s};
        chargeProbe(l);
        boolean main=l.getServer().isSameThread();long t0=main?System.nanoTime():0;
        var gen=l.getChunkSource().getGenerator();var col=gen.getBaseColumn(x,z,l,l.getChunkSource().randomState());
        int min=l.getMinBuildHeight(),floor=min,surface=min;boolean haveSurface=false;
        for(int y=l.getMaxBuildHeight()-1;y>=min;y--){var st=col.getBlock(y);
            if(!haveSurface&&Heightmap.Types.WORLD_SURFACE_WG.isOpaque().test(st)){surface=y+1;haveSurface=true;}
            if(Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(st)){floor=y+1;break;}}
        if(main){long t1=System.nanoTime();String line=CLOCK.add(t1,l.getGameTime(),t1-t0,CampaignGenClock.caller());if(line!=null)com.yourname.radaraddon.RadarAddonMod.LOGGER.info(line);}
        surface=riverSurface(l,x,z,surface);
        memo.put(kf,floor);memo.put(ks,surface);return new int[]{floor,surface};
    }
    /** CAMP-PERF: server-thread generator time (ns) so far this tick. */
    static long genNanosThisTick(ServerLevel l){return CLOCK.tickNanos(l.getGameTime());}
    /** Virtual aircraft terrain probe: interval, grid, and generator probes (cache misses) allowed per tick before aircraft defer theirs. */
    static final int AIR_PROBE_TICKS=100,AIR_CELL=64,PROBES_PER_TICK=2;
    private static long probeTick=-1;private static int probes;
    static boolean probeBudget(long now){return now!=probeTick||probes<PROBES_PER_TICK;}
    /** Generator surface at the centre of the 64-block cell (virtual aircraft keep a 48-block margin above it). */
    static int airHeight(ServerLevel l,double x,double z){
        int cx=Math.floorDiv((int)Math.floor(x),AIR_CELL)*AIR_CELL+AIR_CELL/2,cz=Math.floorDiv((int)Math.floor(z),AIR_CELL)*AIR_CELL+AIR_CELL/2;
        return genHeight(l,cx,cz,Heightmap.Types.WORLD_SURFACE_WG);
    }
    /** 地表没有水（海床高度 = 地表高度）：沼泽、浅滩、河湖不算干地。已加载区块读高度图，未加载读生成器。 */
    public static boolean dry(ServerLevel l,double x,double z){
        int ix=(int)Math.floor(x),iz=(int)Math.floor(z);var c=l.getChunkSource().getChunkNow(ix>>4,iz>>4);
        if(c!=null)return c.getHeight(Heightmap.Types.OCEAN_FLOOR,ix&15,iz&15)>=c.getHeight(Heightmap.Types.MOTION_BLOCKING,ix&15,iz&15); // equal unless water stands on the floor
        return genHeight(l,ix,iz,Heightmap.Types.OCEAN_FLOOR_WG)>=genHeight(l,ix,iz,Heightmap.Types.WORLD_SURFACE_WG);
    }
    /** Far-sea probe cell for virtual ships (block units). */
    static final int SEA_CELL=32;
    static double seaCell(double v){return Math.floor(v/SEA_CELL)*SEA_CELL+SEA_CELL/2d;}
    /** 舰艇需要的最小水深（海平面以下格数）：出生点与虚拟航行都用；实体化体积检查只看水线以上。 */
    static final int SHIP_DEPTH=12;
    /** 生成器海床（OCEAN_FLOOR_WG）在海平面以下至少 depth 格；已加载区块读真实高度图。 */
    static boolean deepWater(ServerLevel l,double x,double z,int depth){
        int ix=(int)Math.floor(x),iz=(int)Math.floor(z);var c=l.getChunkSource().getChunkNow(ix>>4,iz>>4);
        int floor=c!=null?c.getHeight(Heightmap.Types.OCEAN_FLOOR,ix&15,iz&15)+1:genHeight(l,ix,iz,Heightmap.Types.OCEAN_FLOOR_WG);
        return floor<=l.getSeaLevel()-depth;
    }
    /** SH-1 ship AI: the first free y above the sea floor (loaded heightmap; else the generator when {@code probe}, memoised), NaN when unknown. */
    public static double seaFloor(ServerLevel l,int x,int z,boolean probe){
        var c=l.getChunkSource().getChunkNow(x>>4,z>>4);
        if(c!=null){int top=c.getHeight(Heightmap.Types.OCEAN_FLOOR,x&15,z&15);return CampaignRoads.bridgeColumn(x,z)?underBridge(l,c,x,z,top)+1:top+1;}
        return probe?genHeight(l,x,z,Heightmap.Types.OCEAN_FLOOR_WG):Double.NaN;
    }
    /**
     * RD-3: a road bridge deck over water tops the OCEAN_FLOOR heightmap, and the ship chart would read the whole bridge as land
     * (user 10-30: tall arch bridges must not block boats). Down through blocks the roads placed and air to the water, then to the floor
     * under it; a pier (road blocks down to the ground, no water met) or anything not ours keeps the heightmap answer.
     */
    static int underBridge(ServerLevel l,net.minecraft.world.level.chunk.LevelChunk c,int x,int z,int top){
        BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos();int lim=Math.max(l.getMinBuildHeight(),top-140); // deck 60 over the sea + truss
        for(int y=top;y>lim;y--){var b=c.getBlockState(p.set(x,y,z));
            if(!b.getFluidState().isEmpty()){for(int w=y;w>lim;w--){var f=c.getBlockState(p.set(x,w,z));if(f.getFluidState().isEmpty())return f.blocksMotion()?w:top;}return top;}
            if(!b.isAir()&&!CampaignRoads.placedByRoads(l,p,b))return top;}
        return top;
    }
    public static boolean spawnShip(ServerLevel l,CampaignSavedData d,CampaignNode n){
        // Bug fix (10-19): only loaded chunks were checked, so ships almost never spawned away from players. Use the generator noise probe instead.
        for(double radius:new double[]{1800,2600,3400})for(int i=0;i<16;i++){double a=i*Math.PI/8;Vec3 p=n.pos.add(Math.cos(a)*radius,0,Math.sin(a)*radius);
            if(!deepWater(l,p.x,p.z,SHIP_DEPTH)||protectedArea(l,p.x,p.z))continue; // deep open sea, not a lake/shallows where it could never spawn or sail
            // Never next to a player (user 10-22: "像是刷出来的"): a ship within `materialize` became a real hull on the spot. Out past
            // `virtualize` it stays virtual and only shows up once it has sailed in over the horizon.
            if(CampaignRuntime.near(l,p)<d.config.get("virtualize"))continue;
            boolean open=true;for(int k=0;k<4&&open;k++){double b=k*Math.PI/2;if(!deepWater(l,p.x+Math.cos(b)*60,p.z+Math.sin(b)*60,SHIP_DEPTH))open=false;}if(!open)continue;
            CampaignRuntime.newUnit(d,n,CampaignKind.SHIP,new Vec3(p.x,l.getSeaLevel(),p.z));return true;}
        return false; // no deep water near this node (no longer overwrites the node's placement diagnostic)
    }
}
