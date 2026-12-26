package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executors;

/** Offline mapped 1.20.1 classpath. No level, save, client, or server. */
public final class Terrain102Check {
    private static volatile Object sink;

    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    static void cover() {
        var outer = WildlandCover.Scratch.take();
        Arrays.fill(outer.ground, (short) 99);
        Arrays.fill(outer.biomes, (byte) 1);
        var nested = WildlandCover.Scratch.take();
        check(outer != nested);
        nested.release();
        check(outer.ground[0] == 99 && outer.biomes[0] == 1);
        outer.release();
        var next = WildlandCover.Scratch.take();
        check(next == outer);
        for (short y : next.ground) check(y == 0);
        for (byte b : next.biomes) check(b == 0);
        next.release();
    }

    static void allocation() {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        long id = Thread.currentThread().getId();
        for (int i = 0; i < 1000; i++) cover();
        long start = bean.getThreadAllocatedBytes(id);
        for (int i = 0; i < 10000; i++) sink = new WildlandCover.Scratch();
        long mid = bean.getThreadAllocatedBytes(id);
        for (int i = 0; i < 10000; i++) {
            var s = WildlandCover.Scratch.take();
            sink = s;
            s.release();
        }
        long after = bean.getThreadAllocatedBytes(id);
        check(after - mid < 10000);
        System.out.printf("PASS V8 nested, reset, 10000 fresh scratch=%d pooled=%d bytes%n", mid-start, after-mid);
    }

    static Object field(Object value, String name) throws Exception {
        var f = value.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(value);
    }

    static void graph(ContinentNativeColumns columns, boolean retained) throws Exception {
        var map = (Map<?, ?>) ((ThreadLocal<?>) field(columns, "buffers")).get();
        check(map.size() == 1);
        check((field(map.values().iterator().next(), "noise") != null) == retained);
    }

    static void sweep(ContinentNativeColumns dense, ContinentNativeColumns sparse,
                      ContinentNativeColumns grid, int order) throws Exception {
        cover();
        for (int i = 0; i < 512; i++) {
            int p = i * order & 255;
            int x = -16 + (p & 15), z = p >> 4;
            int floor = sparse.floorHeight(x,z), top = sparse.surfaceHeight(x,z);
            check(dense.floorHeight(x,z) == floor && dense.surfaceHeight(x,z) == top);
            check(grid.floorHeight(x,z) == floor && grid.surfaceHeight(x,z) == top);
            if (i == 0) graph(dense,true);
        }
        graph(dense,false);
        graph(sparse,true);
        graph(grid,true);
    }

    public static void main(String[] args) throws Exception {
        allocation();
        if (args.length > 0 && args[0].equals("scratch")) return;
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var lookup = VanillaRegistries.createLookup();
        var settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS);
        var a = settings.getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        var b = settings.getOrThrow(NoiseGeneratorSettings.AMPLIFIED).value();
        var biome = new FixedBiomeSource(lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
        var noises = lookup.lookupOrThrow(Registries.NOISE);
        int seed = 318;
        var state = RandomState.create(a,noises,seed);
        var height = LevelHeightAccessor.create(-64,384);
        var dense = new ContinentNativeColumns(a,state,height);
        var sparse = new ContinentNativeColumns(a,state,height,false);
        var grid = ContinentNativeColumns.evenAndEdgeGrid(a,state,height);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var f = workers.submit(() -> { sweep(dense,sparse,grid,37); return true; });
            var g = workers.submit(() -> { sweep(dense,sparse,grid,-1); return true; });
            check(f.get() && g.get() && dense.builds() == 2 && dense.bufferCount() == 0);
        } finally {
            workers.shutdownNow();
        }
        System.out.println("PASS two workers dense/grid vs sparse floors and surfaces, only complete dense graphs released");
        Object owner = new Object();
        double[] xs = {-512,512,512,-512}, zs = {512,512,-512,-512};
        var table = ZoneDistanceTable.build(xs,zs,(x,z) -> Math.max(Math.abs(x),Math.abs(z)) - 512);
        float[] flat = new float[4], none = new float[0];
        var guide = new ContinentGuide(seed,xs,zs,-512,-512,2,2,1024,flat,flat,flat,flat,flat,flat,none,none,none,none,new int[0]);
        TerrainWorldSnapshot.begin(owner,seed);
        TerrainWorldSnapshot.publish(owner,seed,table,guide);
        var snapshot = TerrainWorldSnapshot.capture(owner,seed);
        var sampler = new ContinentTransitionSampler(a,b,biome,noises,seed,snapshot);
        var other = new ContinentNativeColumns(b,RandomState.create(b,noises,seed),height,false);
        for (int i = 0; i < 2048; i++) {
            int x = -640 + (i & 63), z = -(i >> 6);
            int first = sparse.top(x,z);
            double expected = first + (other.top(x,z) - (double) first) * sampler.weightAt(x,z);
            check(Double.doubleToLongBits(sampler.height(x,z)) == Double.doubleToLongBits(expected));
        }
        sampler.height(-640,0);
        sampler.height(0,0);
        sampler.height(-640,0);
        check(sampler.sampleMisses() == 2049);
        sampler.height(-639,0);
        check(sampler.sampleMisses() == 2050 && sampler.cacheSize() == 2048);
        TerrainWorldSnapshot.end(owner);
        try {
            sampler.height(0,0);
            throw new AssertionError("stale cache hit");
        } catch (CancellationException expected) {
            check(TerrainWorldSnapshot.bound() == null);
        }
        System.out.println("PASS 2048 transition heights, LRU, stale world rejection");
    }
}
