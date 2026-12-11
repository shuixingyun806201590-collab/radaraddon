package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.levelgen.*;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;

/** Independent native MC test: the oracle constructs a real NoiseColumn and scans it. */
public final class SingleCellReview {
    private static final long SEED = 1035533366142517453L;
    private static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);
    private static final com.sun.management.ThreadMXBean MX = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static HolderLookup.Provider lookup;
    private static BiomeSource biomes;
    private static Block airSolid;
    private static int checks;
    private static volatile long sink;

    private static void check(boolean value, String reason) {
        checks++;
        if (!value) throw new AssertionError(reason);
    }
    private static RandomState random(NoiseGeneratorSettings settings) {
        return RandomState.create(settings, lookup.lookupOrThrow(Registries.NOISE), SEED);
    }
    private static NoiseBasedChunkGenerator generator(NoiseGeneratorSettings settings) {
        return new NoiseBasedChunkGenerator(biomes, Holder.direct(settings));
    }
    private static int[] oracle(NoiseBasedChunkGenerator generator, RandomState state, LevelHeightAccessor height, int x, int z) {
        NoiseColumn column = generator.getBaseColumn(x, z, height, state);
        int min = height.getMinBuildHeight(), floor = min, surface = min;
        boolean foundSurface = false;
        for (int y = height.getMaxBuildHeight() - 1; y >= min; y--) {
            BlockState block = column.getBlock(y);
            if (!foundSurface && Heightmap.Types.WORLD_SURFACE_WG.isOpaque().test(block)) {
                surface = y + 1; foundSurface = true;
            }
            if (Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(block)) { floor = y + 1; break; }
        }
        return new int[] {floor, surface};
    }
    private static int[] pair(ContinentNativeColumns columns, LevelHeightAccessor height, int x, int z) {
        int floor = columns.floorHeight(x, z), surface = columns.surfaceHeight(x, z);
        if (surface < floor) surface = height.getMinBuildHeight();
        return new int[] {floor, surface};
    }
    private static int[][] points(int step, int side, int offset) {
        int[][] result = new int[side * side][2]; int i = 0;
        for (int x = 0; x < side; x++) for (int z = 0; z < side; z++) result[i++] = new int[] {10000 + offset + x * step, -10000 + offset + z * step};
        return result;
    }
    private static long[] measure(NoiseBasedChunkGenerator gen, RandomState random, ContinentNativeColumns columns,
            int[][] points, boolean after) {
        long thread = Thread.currentThread().getId(), cpu = MX.getCurrentThreadCpuTime(), bytes = MX.getThreadAllocatedBytes(thread);
        long sum = 0;
        for (int[] p : points) {
            int[] value = after ? pair(columns, HEIGHT, p[0], p[1]) : oracle(gen, random, HEIGHT, p[0], p[1]);
            sum = 31 * sum + value[0]; sum = 31 * sum + value[1];
        }
        long elapsedCpu = MX.getCurrentThreadCpuTime() - cpu, allocated = MX.getThreadAllocatedBytes(thread) - bytes;
        sink = sum;
        return new long[] {elapsedCpu, allocated, sum};
    }
    private static ContinentNativeColumns columns(NoiseGeneratorSettings settings, RandomState state, int spacing) {
        return spacing >= 16 ? ContinentNativeColumns.singleCell(settings, state, HEIGHT) : new ContinentNativeColumns(settings, state, HEIGHT, false);
    }
    private static void benchmark(NoiseGeneratorSettings settings, boolean quick) {
        var state = random(settings); var gen = generator(settings);
        // Warm both concrete native implementations before timing; different coordinates avoid hiding construction.
        for (int warm = 0; warm < 4; warm++) {
            int[][] p = points(32, 16, 4096 * warm);
            var candidate = columns(settings, state, 32);
            long[] a, b;
            if ((warm & 1) == 0) { a = measure(gen, state, candidate, p, false); b = measure(gen, state, candidate, p, true); }
            else { b = measure(gen, state, candidate, p, true); a = measure(gen, state, candidate, p, false); }
            check(a[2] == b[2], "warmup exact checksum round " + warm);
        }
        for (int step : quick ? new int[] {32} : new int[] {32, 8, 2}) {
            for (int round = 0; round < (quick ? 2 : 5); round++) {
                int[][] p = points(step, 16, 32768 + round * 4096);
                var candidate = columns(settings, state, step);
                long[] a, b;
                if ((round & 1) == 0) { a = measure(gen, state, candidate, p, false); b = measure(gen, state, candidate, p, true); }
                else { b = measure(gen, state, candidate, p, true); a = measure(gen, state, candidate, p, false); }
                check(a[2] == b[2], "cold checksum step=" + step + " round=" + round);
                System.out.printf(Locale.ROOT, "BENCH mode=cold step=%d round=%d points=%d beforeCPUms=%.6f afterCPUms=%.6f beforeBytes=%d afterBytes=%d checksum=%d%n", step, round, p.length, a[0]/1e6, b[0]/1e6, a[1], b[1], a[2]);
            }
            if (!quick) for (int round = 0; round < 3; round++) {
                // Only one sparse cell is retained. Repeat one exact point; this is a direct-sampler hit test,
                // not a claim that RoadHeights will issue redundant probes through its own result memo.
                int[][] resident = new int[64][2];
                for(int[] point:resident){point[0]=131072+round*4096;point[1]=-10000;}
                var candidate = columns(settings, state, step);
                measure(gen, state, candidate, resident, true);
                long[] a, b;
                if ((round & 1) == 0) { a = measure(gen, state, candidate, resident, false); b = measure(gen, state, candidate, resident, true); }
                else { b = measure(gen, state, candidate, resident, true); a = measure(gen, state, candidate, resident, false); }
                check(a[2] == b[2], "resident checksum");
                System.out.printf(Locale.ROOT, "BENCH mode=same-cell-hit step=%d round=%d points=%d beforeCPUms=%.6f afterCPUms=%.6f beforeBytes=%d afterBytes=%d checksum=%d%n", step, round, resident.length, a[0]/1e6, b[0]/1e6, a[1], b[1], a[2]);
            }
        }
    }
    private static void exact(String name, NoiseGeneratorSettings settings, LevelHeightAccessor height) throws Exception {
        var state = random(settings); var gen = generator(settings);
        var candidate = ContinentNativeColumns.singleCell(settings, state, height);
        int[][] ps = {{0,0},{-1,-1},{-4,4},{-5,3},{15,-16},{16,-17},{31,32},{-33,-32},{8861,13295},{-33175,3825},{100000,-100000}};
        int wet = 0;
        for (int[] p : ps) {
            int[] want = oracle(gen, state, height, p[0], p[1]);
            int[] got = pair(candidate, height, p[0], p[1]);
            check(Arrays.equals(want, got), name + " pair " + Arrays.toString(p) + " want="+Arrays.toString(want)+" got="+Arrays.toString(got));
            check(candidate.floorHeight(p[0],p[1]) == gen.getBaseHeight(p[0],p[1],Heightmap.Types.OCEAN_FLOOR_WG,height,state), name + " native floor");
            check(candidate.surfaceHeight(p[0],p[1]) == gen.getBaseHeight(p[0],p[1],Heightmap.Types.WORLD_SURFACE_WG,height,state), name + " native surface");
            if(want[1] > want[0]) wet++;
        }
        for (int i=ps.length-1;i>=0;i--) check(Arrays.equals(oracle(gen,state,height,ps[i][0],ps[i][1]),pair(candidate,height,ps[i][0],ps[i][1])), name+" reverse memo");
        System.out.println("EXACT recipe="+name+" points="+ps.length+" waterColumns="+wet);
    }
    private static NoiseGeneratorSettings custom(NoiseGeneratorSettings s, BlockState block) {
        var r = s.noiseRouter(); var f = DensityFunctions.yClampedGradient(0,120,-1,1);
        return new NoiseGeneratorSettings(s.noiseSettings(), block, Blocks.WATER.defaultBlockState(),
            new NoiseRouter(r.barrierNoise(),r.fluidLevelFloodednessNoise(),r.fluidLevelSpreadNoise(),r.lavaNoise(),r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),r.initialDensityWithoutJaggedness(),f,r.veinToggle(),r.veinRidged(),r.veinGap()),
            s.surfaceRule(),s.spawnTarget(),63,true,false,false,false);
    }
    private static void cache(NoiseGeneratorSettings settings) throws Exception {
        var state=random(settings);var gen=generator(settings);var c=ContinentNativeColumns.singleCell(settings,state,HEIGHT);
        for(int i=0;i<70;i++){int x=-20000+i*32,z=-17;check(Arrays.equals(oracle(gen,state,HEIGHT,x,z),pair(c,HEIGHT,x,z)),"sparse stream exact "+i);check(c.bufferCount()==1,"single-cell retained count "+i);}
        long before=c.builds();pair(c,HEIGHT,-20000,-17);check(c.builds()==before+1,"previous single cell rebuilt");
        int[][] p={{-8,-8},{-5,-5},{-7,-8},{-5,-6},{-8,-5},{-6,-7},{-7,-7}};
        for(int round=0;round<3;round++)for(int i=p.length-1;i>=0;i--)check(Arrays.equals(oracle(gen,state,HEIGHT,p[i][0],p[i][1]),pair(c,HEIGHT,p[i][0],p[i][1])),"within-cell shuffled column exact");
        var shared=ContinentNativeColumns.singleCell(settings,state,HEIGHT);var workers=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);
        try {
            Callable<long[]> task=()->{gate.await();int[] v=pair(shared,HEIGHT,-17,19);return new long[]{v[0],v[1],shared.bufferCount()};};
            Future<long[]> a=workers.submit(task),b=workers.submit(task);gate.countDown();long[] av=a.get(),bv=b.get();
            check(Arrays.equals(av,bv)&&av[2]==1,"concurrent same object isolated caches exact");check(shared.builds()==2,"two workers build independent buffers");check(shared.bufferCount()==0,"main thread no worker buffers");
        }finally{workers.shutdownNow();}
        Field cells=ContinentNativeColumns.class.getDeclaredField("cells"),batch=ContinentNativeColumns.class.getDeclaredField("batchCell");cells.setAccessible(true);batch.setAccessible(true);
        check(cells.getInt(c)==1&&!batch.getBoolean(c),"factory uses single nonbatch cell");
        var dense=new ContinentNativeColumns(settings,state,HEIGHT);var fine=new ContinentNativeColumns(settings,state,HEIGHT,false);
        check(cells.getInt(dense)==4&&batch.getBoolean(dense),"three-argument dense semantics retained");check(cells.getInt(fine)==4&&!batch.getBoolean(fine),"four-argument fine semantics retained");
        for(int i=0;i<67;i++){pair(fine,HEIGHT,20000+i*32,-17);check(fine.bufferCount()<=64,"fine-grid original64 LRU bounded");}
        check(fine.bufferCount()==64,"fine-grid original64 LRU full");long oldBuilds=fine.builds();pair(fine,HEIGHT,20000,-17);check(fine.builds()==oldBuilds+1,"fine-grid original64 LRU eviction");
        System.out.println("CACHE sparse-last-cell/original64 eviction/shuffle/thread-isolation/constructor-contract PASS");
    }
    public static void main(String[] args) throws Exception {
        boolean quick=Arrays.asList(args).contains("--quick"); boolean benchOnly=Arrays.asList(args).contains("--bench-only");
        SharedConstants.tryDetectVersion();
        if(!quick&&!benchOnly){Field f=Bootstrap.class.getDeclaredField("isBootstrapped");f.setAccessible(true);f.setBoolean(null,true);try{airSolid=Registry.register(BuiltInRegistries.BLOCK,new net.minecraft.resources.ResourceLocation("sead_review","air_solid"),new Block(BlockBehaviour.Properties.of().air().forceSolidOn()));}finally{f.setBoolean(null,false);}}
        Bootstrap.bootStrap();for(Block b:BuiltInRegistries.BLOCK)for(BlockState s:b.getStateDefinition().getPossibleStates())s.initCache();
        check(Blocks.STONE.defaultBlockState().blocksMotion()&&!Blocks.WATER.defaultBlockState().blocksMotion(),"real block state caches");
        lookup=VanillaRegistries.createLookup();biomes=new FixedBiomeSource(lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
        MX.setThreadAllocatedMemoryEnabled(true);MX.setThreadCpuTimeEnabled(true);
        var overworld=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        if(!quick&&!benchOnly){
            for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.LARGE_BIOMES,NoiseGeneratorSettings.AMPLIFIED,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END,NoiseGeneratorSettings.CAVES,NoiseGeneratorSettings.FLOATING_ISLANDS)){
                var s=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();var n=s.noiseSettings();
                exact(key.location().getPath(),s,LevelHeightAccessor.create(n.minY(),n.height()));
                exact(key.location().getPath()+"-clipped",s,LevelHeightAccessor.create(n.minY()+16,64));
                exact(key.location().getPath()+"-empty",s,LevelHeightAccessor.create(n.minY(),0));
            }
            exact("default-air",custom(overworld,Blocks.AIR.defaultBlockState()),HEIGHT);
            check(airSolid.defaultBlockState().isAir()&&airSolid.defaultBlockState().blocksMotion(),"air-solid real registered block");
            var s=custom(overworld,airSolid.defaultBlockState());exact("air-solid",s,HEIGHT);int[] pair=oracle(generator(s),random(s),HEIGHT,0,0);check(pair[0]>pair[1]&&pair[1]==-64,"old scan terminates before surface air-solid");
            cache(overworld);
        }
        if(!Arrays.asList(args).contains("--checks-only"))benchmark(overworld,quick);
        System.out.println("REVIEW_PASS checks="+checks+"; real vanilla MC + getter bridge, no Forge/Mixin/game-launch claim");
    }
}
