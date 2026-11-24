import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Heights and biomes on a grid from the real 1.20.1 generator, vanilla data or vanilla + a data pack zip (Epic Terrain).
 *  java ETRender <seed> <x0> <z0> <nx> <nz> <grid> <out.bin> [pack.zip] */
public class ETRender {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        int x0 = Integer.parseInt(a[1]), z0 = Integer.parseInt(a[2]), nx = Integer.parseInt(a[3]), nz = Integer.parseInt(a[4]), g = Integer.parseInt(a[5]);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        List<PackResources> packs = new ArrayList<>();
        packs.add(new ServerPacksSource().getVanillaPack());
        if (a.length > 7) packs.add(new FilePackResources("pack", new File(a[7]), false));
        MultiPackResourceManager rm = new MultiPackResourceManager(PackType.SERVER_DATA, packs);
        RegistryAccess.Frozen wg = RegistryDataLoader.load(rm, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), RegistryDataLoader.WORLDGEN_REGISTRIES);
        NoiseGeneratorSettings ow = wg.registryOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        RandomState rs = RandomState.create(ow, wg.lookupOrThrow(Registries.NOISE), seed);
        BiomeSource bs = MultiNoiseBiomeSource.createFromPreset(wg.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        NoiseBasedChunkGenerator gen = new NoiseBasedChunkGenerator(bs, Holder.direct(ow));
        LevelHeightAccessor H = LevelHeightAccessor.create(ow.noiseSettings().minY(), ow.noiseSettings().height());
        System.out.printf("noise settings: min_y %d height %d; packs %d%n", ow.noiseSettings().minY(), ow.noiseSettings().height(), packs.size());
        short[] h = new short[nx * nz]; String[] b = new String[nx * nz];
        long t0 = System.nanoTime();
        ExecutorService ex = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < nx; i++) {
            final int ii = i;
            fs.add(ex.submit(() -> {
                for (int k = 0; k < nz; k++) {
                    int x = x0 + ii * g, z = z0 + k * g;
                    int y = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, H, rs) - 1;
                    h[ii * nz + k] = (short) y;
                    Holder<Biome> hb = bs.getNoiseBiome(x >> 2, Math.max(y, 62) >> 2, z >> 2, rs.sampler());
                    b[ii * nz + k] = hb.unwrapKey().map(kk -> kk.location().getPath()).orElse("?");
                }
            }));
        }
        for (Future<?> f : fs) f.get();
        ex.shutdown();
        System.out.printf("sampled %d columns in %.0f s%n", nx * nz, (System.nanoTime() - t0) / 1e9);
        Map<String, Integer> ids = new LinkedHashMap<>();
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(a[6])))) {
            o.writeInt(nx); o.writeInt(nz); o.writeInt(x0); o.writeInt(z0); o.writeInt(g);
            for (short s : h) o.writeShort(s);
            for (String s : b) o.writeByte(ids.computeIfAbsent(s, kk -> ids.size()));
            o.writeInt(ids.size());
            for (String s : ids.keySet()) o.writeUTF(s);
        }
    }
}
