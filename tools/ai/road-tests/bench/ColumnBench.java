// RD-2 (tools/ai/road_column_bench.py): ms per vanilla 1.20.1 overworld noise column, getBaseHeight vs getBaseColumn. Mojang names.
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

public class ColumnBench {
  public static void main(String[] a) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    HolderLookup.Provider p = VanillaRegistries.createLookup();
    Holder<NoiseGeneratorSettings> settings = p.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
    var noises = p.lookupOrThrow(Registries.NOISE);
    BiomeSource biomes = new FixedBiomeSource(p.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
    long seed = Long.parseLong(a.length > 0 ? a[0] : "12345");
    int n = Integer.parseInt(a.length > 1 ? a[1] : "3000");
    NoiseBasedChunkGenerator gen = new NoiseBasedChunkGenerator(biomes, settings);
    RandomState rs = RandomState.create(settings.value(), noises, seed);
    LevelHeightAccessor h = LevelHeightAccessor.create(-64, 384);
    java.util.Random r = new java.util.Random(1);
    // warm up
    for (int i = 0; i < 2000; i++) gen.getBaseHeight(-10000 + r.nextInt(16000), -10000 + r.nextInt(16000), Heightmap.Types.WORLD_SURFACE_WG, h, rs);
    for (int round = 0; round < 3; round++) {
      long t0 = System.nanoTime(); long sum = 0;
      for (int i = 0; i < n; i++) sum += gen.getBaseHeight(-17000 + r.nextInt(14000), -17000 + r.nextInt(14000), Heightmap.Types.WORLD_SURFACE_WG, h, rs);
      long t1 = System.nanoTime();
      for (int i = 0; i < n; i++) sum += gen.getBaseHeight(-17000 + r.nextInt(14000), -17000 + r.nextInt(14000), Heightmap.Types.OCEAN_FLOOR_WG, h, rs);
      long t2 = System.nanoTime();
      int water = 0;
      for (int i = 0; i < n; i++) {
        NoiseColumn c = gen.getBaseColumn(-17000 + r.nextInt(14000), -17000 + r.nextInt(14000), h, rs);
        int surf = Integer.MIN_VALUE, floor = Integer.MIN_VALUE;
        for (int y = 319; y >= -64; y--) { var s = c.getBlock(y); if (surf == Integer.MIN_VALUE && Heightmap.Types.WORLD_SURFACE_WG.isOpaque().test(s)) surf = y + 1; if (Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(s)) { floor = y + 1; break; } }
        if (surf > floor) water++; sum += surf + floor;
      }
      long t3 = System.nanoTime();
      System.out.printf("round %d: WORLD_SURFACE_WG %.3f ms  OCEAN_FLOOR_WG %.3f ms  getBaseColumn+scan %.3f ms  (water cols %d/%d) %d%n", round, (t1-t0)/1e6/n, (t2-t1)/1e6/n, (t3-t2)/1e6/n, water, n, sum%7);
    }
  }
}
