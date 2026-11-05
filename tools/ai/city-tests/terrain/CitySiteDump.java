import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPOutputStream;

/**
 * CITY-21 §11: one site's square of the vanilla 1.20.1 generator (ground = OCEAN_FLOOR_WG - 1, water surface = WORLD_SURFACE_WG - 1
 * where above it) in CityTerrainDump's format, to plan a site the capital simulation (CityCapitalSim) met again offline.
 * Usage: java CitySiteDump <seed> <x> <z> <size> <out.bin.gz>   (classpath: mapped.jar and its libraries)
 */
public class CitySiteDump {
    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider p = VanillaRegistries.createLookup();
        Holder<NoiseGeneratorSettings> settings = p.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        BiomeSource biomes = MultiNoiseBiomeSource.createFromPreset(p.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        long seed = Long.parseLong(a[0]);
        int cx = Integer.parseInt(a[1]), cz = Integer.parseInt(a[2]), size = Integer.parseInt(a[3]), half = size / 2;
        NoiseBasedChunkGenerator gen = new NoiseBasedChunkGenerator(biomes, settings);
        RandomState rs = RandomState.create(settings.value(), p.lookupOrThrow(Registries.NOISE), seed);
        LevelHeightAccessor h = LevelHeightAccessor.create(-64, 384);
        short[] g = new short[size * size], w = new short[size * size];
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors()));
        List<Future<?>> fs = new ArrayList<>();
        for (int i0 = 0; i0 < size; i0++) {
            final int i = i0;
            fs.add(pool.submit(() -> {
                for (int j = 0; j < size; j++) {
                    int x = cx - half + i, z = cz - half + j;
                    int gg = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, h, rs) - 1, su = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, h, rs) - 1;
                    g[i * size + j] = (short) gg;
                    w[i * size + j] = su > gg ? (short) su : Short.MIN_VALUE;
                }
            }));
        }
        for (Future<?> f : fs) f.get();
        pool.shutdown();
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(a[4]))))) {
            o.writeBytes("CTD1");
            o.writeInt(cx - half); o.writeInt(cz - half); o.writeInt(size); o.writeInt(63);
            for (short s : g) o.writeShort(s);
            for (short s : w) o.writeShort(s);
        }
        System.out.println("wrote " + a[4]);
    }
}
