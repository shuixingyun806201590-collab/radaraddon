// RD-2 (tools/ai/road_column_bench.py): the one-column scan used by CampaignRoadNoise.column equals the two getBaseHeight calls.
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;
public class ColumnEq {
  public static void main(String[] a) {
    SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
    HolderLookup.Provider p = VanillaRegistries.createLookup();
    Holder<NoiseGeneratorSettings> settings = p.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
    NoiseBasedChunkGenerator gen = new NoiseBasedChunkGenerator(new FixedBiomeSource(p.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS)), settings);
    RandomState rs = RandomState.create(settings.value(), p.lookupOrThrow(Registries.NOISE), 987654321L);
    LevelHeightAccessor h = LevelHeightAccessor.create(-64, 384);
    java.util.Random r = new java.util.Random(2); int bad = 0, n = 1500, water = 0;
    for (int i = 0; i < n; i++) {
      int x = -17000 + r.nextInt(14000), z = -17000 + r.nextInt(14000);
      int s0 = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, h, rs), f0 = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, h, rs);
      NoiseColumn c = gen.getBaseColumn(x, z, h, rs);
      int surf = h.getMinBuildHeight(), floor = h.getMinBuildHeight(); boolean gotS = false;
      for (int y = h.getMaxBuildHeight() - 1; y >= h.getMinBuildHeight(); y--) { var st = c.getBlock(y); if (!gotS && Heightmap.Types.WORLD_SURFACE_WG.isOpaque().test(st)) { surf = y + 1; gotS = true; } if (Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(st)) { floor = y + 1; break; } }
      if (surf != s0 || floor != f0) { bad++; if (bad < 5) System.out.println("mismatch " + x + "," + z + " " + s0 + "/" + surf + " " + f0 + "/" + floor); }
      if (s0 > f0) water++;
    }
    System.out.println("columns " + n + " mismatches " + bad + " water " + water);
  }
}
