import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.*;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

/**
 * TERR-2 offline bench (card 3.4, 4): the repo's real classes (ContinentGuideBuilder, ContinentField, ContinentShaping, the gap
 * filler, TERR-1's distance table) on the real 1.20.1 generator. The pack is mimicked by rebinding the registry holders of the six
 * overridden density functions (TK-024: rebinding the Holder.Reference reaches every reference) and a new NoiseRouter for
 * temperature, vegetation and final density; the JSON pack itself is checked by the real-game run.
 * <p>{@code java ContinentBench all <seed> <outDir> [grid=40]}: guide build (time, memory), outside/no-guide = vanilla checks,
 * full map pack + vanilla (audits, images), 3D column check, river checks, two local maps (4 blocks) with images.
 * {@code java ContinentBench cmp <seed> <outDir> <tsv>}: container column heights against offline.
 */
public class ContinentBench {
	static final LevelHeightAccessor H = LevelHeightAccessor.create(-64, 384);
	static double[] XS, ZS;
	static ZoneDistanceTable TABLE;
	static NoiseRouter ROUTER;
	static ContinentGuide GUIDE;

	record Gen(NoiseBasedChunkGenerator gen, RandomState rs, BiomeSource bs) {
		int top(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, H, rs) - 1; }
		String biome(int x, int y, int z) {
			return bs.getNoiseBiome(x >> 2, Math.max(y, 62) >> 2, z >> 2, rs.sampler()).unwrapKey().map(k -> k.location().getPath()).orElse("?");
		}
	}

	static DensityFunction rewrap(DensityFunction f, ContinentField.Role role, DensityFunction erosion) {
		if (f instanceof DensityFunctions.MarkerOrMarked m) {
			DensityFunction in = rewrap(m.wrapped(), role, erosion);
			return switch (((Object) m.type()).toString()) {
				case "FlatCache" -> DensityFunctions.flatCache(in);
				case "Cache2D" -> DensityFunctions.cache2d(in);
				case "CacheOnce" -> DensityFunctions.cacheOnce(in);
				case "CacheAllInCell" -> DensityFunctions.cacheAllInCell(in);
				case "Interpolated" -> DensityFunctions.interpolated(in);
				default -> throw new IllegalStateException("marker " + m.type());
			};
		}
		return new ContinentField(role, f, java.util.Optional.ofNullable(erosion), java.util.Optional.empty());
	}

	/** The y 240..256 top slide gradient (identified by its value 0.5 at y248) wrapped in role top_slide, as the pack does. */
	static DensityFunction wrapSlide(DensityFunction f) {
		if (f.getClass().getSimpleName().equals("YClampedGradient") && Math.abs(f.compute(new DensityFunction.SinglePointContext(0, 248, 0)) - 0.5) < 1e-9)
			return new ContinentField(ContinentField.Role.TOP_SLIDE, f);
		return f;
	}

	static HolderLookup.Provider VANILLA;

	static Gen gen(long seed, boolean pack) throws Exception {
		HolderLookup.Provider P = VanillaRegistries.createLookup();
		VANILLA = P;
		NoiseGeneratorSettings ow = P.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
		NoiseGeneratorSettings s = ow;
		if (pack) {
			var df = P.lookupOrThrow(Registries.DENSITY_FUNCTION);
			String[][] bind = {{"overworld/continents", "CONTINENTS"}, {"overworld/erosion", "EROSION"}, {"overworld/ridges", "RIDGES"},
					{"overworld/offset", "OFFSET"}, {"overworld/base_3d_noise", "BASE_3D"}, {"overworld/caves/entrances", "ENTRANCES"}};
			java.lang.reflect.Field f = Holder.Reference.class.getDeclaredField("value");
			f.setAccessible(true);
			for (String[] b : bind) {
				Holder.Reference<DensityFunction> h = df.getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, new ResourceLocation(b[0])));
				ContinentField.Role role = ContinentField.Role.valueOf(b[1]);
				f.set(h, rewrap(h.value(), role, null));
			}
			NoiseRouter r = ow.noiseRouter();
			NoiseRouter r2 = new NoiseRouter(r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
					new ContinentField(ContinentField.Role.TEMPERATURE, r.temperature()), new ContinentField(ContinentField.Role.VEGETATION, r.vegetation()),
					r.continents(), new ContinentField(ContinentField.Role.BIOME_EROSION, r.erosion()), r.depth(), r.ridges(), r.initialDensityWithoutJaggedness(),
					new ContinentField(ContinentField.Role.FINAL, r.finalDensity().mapAll(ContinentBench::wrapSlide)), r.veinToggle(), r.veinRidged(), r.veinGap());
			s = new NoiseGeneratorSettings(ow.noiseSettings(), ow.defaultBlock(), ow.defaultFluid(), r2, ow.surfaceRule(), ow.spawnTarget(),
					ow.seaLevel(), ow.disableMobGeneration(), ow.aquifersEnabled(), ow.oreVeinsEnabled(), ow.useLegacyRandomSource());
		}
		RandomState rs = RandomState.create(s, P.lookupOrThrow(Registries.NOISE), seed);
		BiomeSource bs = MultiNoiseBiomeSource.createFromPreset(P.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
				.getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
		return new Gen(new NoiseBasedChunkGenerator(bs, Holder.direct(s)), rs, bs);
	}

	static void out(String fmt, Object... a) { System.out.printf(fmt + "%n", a); }

	static boolean CHECK(String name, boolean ok, String detail) {
		out("CHECK %s %s: %s", ok ? "PASS" : "FAIL", name, detail);
		return ok;
	}

	public static void main(String[] a) throws Exception {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		String mode = a[0];
		long seed = Long.parseLong(a[1]);
		File dir = new File(a[2]);
		dir.mkdirs();
		var shape = CampaignSingleZone.shape(seed);
		XS = shape.xs(); ZS = shape.zs();
		TABLE = ZoneDistanceTable.build(XS, ZS, (x, z) -> CampaignSingleZone.signedDistance(XS, ZS, x, z));
		Gen V = gen(seed, false), Z = gen(seed, true);
		ROUTER = Z.rs.router();
		ZoneTerrain.set(TABLE);
		File gf = new File(dir, "guide.bin");
		if (mode.equals("cmp")) { cmp(seed, dir, a[3], Z, V); return; }

		// ---- guide build: both stages, river ground sampled through the pack generator (as at server start)
		long mem0 = usedMem();
		long t0 = System.nanoTime();
		ContinentGuide g = ContinentGuideBuilder.buildAll(seed, XS, ZS, Z::top);
		double secs = (System.nanoTime() - t0) / 1e9;
		ContinentTerrain.set(g);
		GUIDE = g;
		long mem1 = usedMem();
		try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(gf)))) { g.write(o); }
		ContinentGuide back;
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(gf)))) { back = ContinentGuide.read(in); }
		out("GUIDE %s; build incl. ground sampling %.2f s (%d cores); heap delta %.1f MB; file %d bytes", g, secs,
				Runtime.getRuntime().availableProcessors(), (mem1 - mem0) / 1048576.0, gf.length());
		CHECK("guide build <= 10 s", secs <= 10, String.format("%.2f s", secs));
		CHECK("guide memory <= 32 MB", g.bytes() <= 32L << 20, String.format("%.1f MB", g.bytes() / 1048576.0));
		CHECK("guide file round trip", back != null && back.bytes() == g.bytes() && back.matches(seed, XS, ZS), "read back");
		ContinentGuide g2 = ContinentGuideBuilder.buildAll(seed, XS, ZS, Z::top);
		ContinentTerrain.set(g);
		ByteArrayOutputStream b1 = new ByteArrayOutputStream(), b2 = new ByteArrayOutputStream();
		g.write(new DataOutputStream(b1)); g2.write(new DataOutputStream(b2));
		CHECK("guide deterministic", Arrays.equals(b1.toByteArray(), b2.toByteArray()), "two builds bit for bit");

		{   // points of interest for the container run: biggest drop, a plains river, a fjord, a pass of the main range
			int[] drop = biggestDrop(g), plain = plainsRiver(g);
			try (PrintWriter pw = new PrintWriter(new File(dir, "poi.txt"))) {
				if (drop != null) pw.println("drop " + drop[0] + " " + drop[1]);
				if (plain != null) pw.println("plains " + plain[0] + " " + plain[1]);
				boolean f = false, pa = false;
				for (double[] mk : ContinentGuideBuilder.build(seed, XS, ZS).landmarks()) {
					if (mk[0] == 0 && !f) { pw.println("fjord " + (int) mk[1] + " " + (int) mk[2]); f = true; }
					if (mk[0] == 1 && !pa) { pw.println("pass " + (int) mk[1] + " " + (int) mk[2]); pa = true; }
					if (mk[0] == 2) pw.println("range " + (int) mk[1] + " " + (int) mk[2]);
				}
			}
			ContinentTerrain.set(g);
		}
		if (a.length > 4 && a[4].equals("guideonly")) return;
		if (a.length > 4 && a[4].equals("otime")) {          // outside-zone overhead: column heights, pack vs vanilla alternating
			Random r = new Random(17);
			int nn = 2000, rounds = 20;
			int[][] pts = new int[nn][];
			for (int i = 0; i < nn; ) {
				int x = (int) (g.x0 - 4000 + r.nextDouble() * (g.nx * g.cell + 8000)), z = (int) (g.z0 - 4000 + r.nextDouble() * (g.nz * g.cell + 8000));
				if (TABLE.distance(x, z) > 300) pts[i++] = new int[]{x, z};
			}
			double[] ratio = new double[rounds];
			long sink = 0;
			for (int rd = 0; rd < rounds; rd++) {
				long[] t = new long[2];
				for (int pass = 0; pass < 2; pass++) {
					boolean pack = (pass == 0) == (rd % 2 == 0);
					Gen G = pack ? Z : V;
					long tt = System.nanoTime();
					for (int[] q : pts) sink += G.top(q[0], q[1]);
					t[pack ? 0 : 1] = System.nanoTime() - tt;
				}
				ratio[rd] = (double) t[0] / t[1];
			}
			double[] srt = ratio.clone();
			Arrays.sort(srt);
			out("OTIME outside columns: pack / vanilla median x%.3f over %d rounds (rounds 0-3 warm-up included: %s) %d", srt[rounds / 2], rounds, Arrays.toString(Arrays.copyOf(ratio, 6)), sink % 2);
			return;
		}
		if (a.length > 4 && a[4].equals("view")) {          // view <name> <x> <z> ...: 200 x 200 samples every 8 blocks, rendered
			for (int k = 5; k + 2 < a.length; k += 3) {
				int x = Integer.parseInt(a[k + 1]), z = Integer.parseInt(a[k + 2]);
				int st = Integer.getInteger("bench.viewStep", 8);
				render(map(Z, x - 100 * st, z - 100 * st, 200, 200, st), g, new File(dir, "view-" + a[k] + ".png"), true);
			}
			return;
		}
		if (a.length > 4 && a[4].equals("climate")) {       // climate <x> <z>: 200 x 200 every 8, one grey image per climate parameter
			int cx = Integer.parseInt(a[5]), cz = Integer.parseInt(a[6]), n = 200;
			double[][] v = new double[15][n * n];
			String[] nm = {"temperature", "humidity", "continents", "erosion", "depth", "weirdness", "height", "g-erosion", "g-lift", "g-slide", "g-coast", "zone-d", "offset", "v-offset", "v-height"};
			java.util.Map<String, Integer> names = new java.util.TreeMap<>();
			String[] bn = new String[n * n];
			IntStream.range(0, n * n).parallel().forEach(i -> {
				int x = cx - 800 + (i % n) * 8, z = cz - 800 + (i / n) * 8, y = Math.max(Z.top(x, z), 62);
				net.minecraft.world.level.biome.Climate.TargetPoint t = Z.rs().sampler().sample(x >> 2, y >> 2, z >> 2);
				v[0][i] = t.temperature() / 10000.0; v[1][i] = t.humidity() / 10000.0; v[2][i] = t.continentalness() / 10000.0;
				v[3][i] = t.erosion() / 10000.0; v[4][i] = t.depth() / 10000.0; v[5][i] = t.weirdness() / 10000.0; v[6][i] = y;
				v[7][i] = g.erosion(x, z); v[8][i] = g.lift(x, z); v[9][i] = g.slide(x, z); v[10][i] = g.coast(x, z); v[11][i] = TABLE.distance(x, z);
				v[12][i] = ROUTER.depth().compute(new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(x, 64, z)) - 0.5;
				v[13][i] = V.rs().router().depth().compute(new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(x, 64, z)) - 0.5; v[14][i] = V.top(x, z);
				String b = Z.biome(x, y, z);
				bn[i] = b;
				synchronized (names) { names.merge(b, 1, Integer::sum); }
			});
			out("CLIMATE biomes %s", names);
			try (java.io.PrintWriter pw = new java.io.PrintWriter(new File(dir, "climate.tsv"))) {
				pw.println(String.join("\t", nm));
				for (int i = 0; i < n * n; i++) { StringBuilder sb = new StringBuilder(); for (int k = 0; k < nm.length; k++) sb.append(k > 0 ? "\t" : "").append((float) v[k][i]); sb.append("\t").append(bn[i]); pw.println(sb); }
			}
			for (int k = 0; k < nm.length; k++) {
				double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
				for (double q : v[k]) { lo = Math.min(lo, q); hi = Math.max(hi, q); }
				BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
				for (int i = 0; i < n * n; i++) { int c = (int) (255 * (v[k][i] - lo) / Math.max(1e-9, hi - lo)); im.setRGB(i % n, i / n, rgb(c, c, c)); }
				ImageIO.write(im, "png", new File(dir, "climate-" + nm[k] + ".png"));
				out("CLIMATE %s %.3f..%.3f", nm[k], lo, hi);
			}
			return;
		}
		if (a.length > 4 && a[4].equals("probe")) {
			for (int k = 5; k + 1 < a.length; k += 2) {
				int x = Integer.parseInt(a[k]), z = Integer.parseInt(a[k + 1]);
				double[] r = new double[3];
				boolean has = g.river(x, z, r);
				NoiseColumn col = Z.gen.getBaseColumn(x, z, H, Z.rs);
				StringBuilder sb = new StringBuilder();
				for (int y = Integer.getInteger("probe.top", 75); y >= Integer.getInteger("probe.top", 75) - 40; y--) sb.append(col.getBlock(y).isAir() ? '.' : col.getBlock(y).getFluidState().isEmpty() ? '#' : '~');
				out("PROBE %d %d river %s rd %.2f w %.2f wl %.1f top %d d %.0f y75..50 %s", x, z, has, r[0], r[1], r[2], Z.top(x, z), TABLE.distance(x, z), sb);
			}
			return;
		}
		int grid = a.length > 3 ? Integer.parseInt(a[3]) : 40;
		if (Boolean.getBoolean("bench.quick")) { columns(Z, g, 12000); rivers(Z, g); return; }
		// ---- outside + no-guide equality, and the full map
		int fx0 = (int) g.x0, fz0 = (int) g.z0, fnx = (int) (g.nx * g.cell / grid), fnz = (int) (g.nz * g.cell / grid);
		Map m = map(Z, fx0, fz0, fnx, fnz, grid), mv = map(V, fx0, fz0, fnx, fnz, grid);
		int outN = 0, outDiffH = 0, outDiffB = 0;
		for (int i = 0; i < m.h.length; i++) {
			if (TABLE.distance(m.x(i), m.z(i)) <= 256) continue;
			outN++;
			if (m.h[i] != mv.h[i]) outDiffH++;
			if (!m.b[i].equals(mv.b[i])) outDiffB++;
		}
		CHECK("outside (d > 256) heights = vanilla", outDiffH == 0, outN + " columns, " + outDiffH + " differ");
		CHECK("outside (d > 256) biomes = vanilla", outDiffB == 0, outN + " columns, " + outDiffB + " differ");
		{   // pack router with no guide and no table = vanilla (pack enabled on a world without a zone)
			ContinentTerrain.set(null); ZoneTerrain.set(null);
			Random r = new Random(5);
			int n = 4000, dh = 0, db = 0;
			int[] xs = new int[n], zs = new int[n];
			for (int i = 0; i < n; i++) { xs[i] = fx0 + r.nextInt(fnx * grid); zs[i] = fz0 + r.nextInt(fnz * grid); }
			int[] hz = new int[n], hv = new int[n];
			String[] bz = new String[n], bv = new String[n];
			IntStream.range(0, n).parallel().forEach(i -> { hz[i] = Z.top(xs[i], zs[i]); hv[i] = V.top(xs[i], zs[i]);
				bz[i] = Z.biome(xs[i], hz[i], zs[i]); bv[i] = V.biome(xs[i], hv[i], zs[i]); });
			for (int i = 0; i < n; i++) { if (hz[i] != hv[i]) dh++; if (!bz[i].equals(bv[i])) db++; }
			CHECK("pack without zone = vanilla", dh == 0 && db == 0, n + " columns in the zone window: " + dh + " heights, " + db + " biomes differ");
			ContinentTerrain.set(g); ZoneTerrain.set(TABLE);
		}
		auditMaps(m, mv, g);
		dumpHeights(m, new File(dir, "heights-pack.bin")); dumpHeights(mv, new File(dir, "heights-vanilla.bin"));
		ridgeReport(Z, g, seed, m);
		rangeShape(Z, g, seed, m);
		render(m, g, new File(dir, "full-pack.png"), true);
		render(mv, g, new File(dir, "full-vanilla.png"), false);
		if (Boolean.getBoolean("bench.mapOnly")) return;

		columns(Z, g, 12000);
		rivers(Z, g);
		// two local maps at 4 blocks: the highest river where it drops most (escarpment / falls) and a plains river
		int[] drop = biggestDrop(g), plain = plainsRiver(g);
		for (int[] w : new int[][]{drop, plain}) {
			if (w == null) continue;
			int s = 4, nn = 200;
			Map lm = map(Z, w[0] - nn * s / 2, w[1] - nn * s / 2, nn, nn, s);
			String tag = w == drop ? "zoom-drop" : "zoom-plains";
			render(lm, g, new File(dir, tag + ".png"), true);
			out("LOCAL %s at %d %d (%dx%d every %d)", tag, w[0], w[1], nn, nn, s);
			localRivers(lm, g, tag);
		}
	}

	static long usedMem() {
		Runtime r = Runtime.getRuntime();
		for (int i = 0; i < 3; i++) System.gc();
		return r.totalMemory() - r.freeMemory();
	}

	// ------------------------------------------------------------ maps
	static final class Map {
		final int x0, z0, nx, nz, g;
		final short[] h;
		final String[] b;
		Map(int x0, int z0, int nx, int nz, int g) { this.x0 = x0; this.z0 = z0; this.nx = nx; this.nz = nz; this.g = g; h = new short[nx * nz]; b = new String[nx * nz]; }
		int x(int i) { return x0 + (i % nx) * g; }
		int z(int i) { return z0 + (i / nx) * g; }
	}

	static Map map(Gen G, int x0, int z0, int nx, int nz, int g) {
		Map m = new Map(x0, z0, nx, nz, g);
		long t0 = System.nanoTime();
		IntStream.range(0, nx * nz).parallel().forEach(i -> {
			int x = m.x(i), z = m.z(i);
			int y = G.top(x, z);
			m.h[i] = (short) y;
			m.b[i] = G.biome(x, y, z);
		});
		out("map %dx%d every %d in %.0f s", nx, nz, g, (System.nanoTime() - t0) / 1e9);
		return m;
	}

	static String cls(String n) {
		if (n.contains("river")) return "river";
		if (n.contains("ocean")) return "sea";
		if (n.equals("plains") || n.equals("sunflower_plains") || n.equals("meadow") || n.equals("cherry_grove")) return "plains";
		if (n.contains("swamp")) return "marsh";
		if (n.contains("beach")) return "beach";
		if (n.equals("stony_shore")) return "mountain";
		if (n.contains("savanna")) return "steppe";
		if (n.contains("desert") || n.contains("badlands")) return "desert";
		if (n.equals("snowy_slopes") || n.equals("frozen_peaks") || n.equals("jagged_peaks") || n.equals("ice_spikes")) return "snowcap";
		if (n.contains("peaks") || n.contains("windswept") || n.contains("slopes")) return "mountain";
		if (n.equals("snowy_plains")) return "snowplain";
		if (n.contains("taiga") || n.equals("grove")) return "taiga";
		if (n.contains("forest") || n.contains("jungle") || n.contains("bamboo")) return "forest";
		if (n.equals("mushroom_fields")) return "mushroom";
		return "plains";
	}

	static final Set<String> SNOWY = Set.of("snowy_plains", "snowy_taiga", "snowy_slopes", "frozen_peaks", "jagged_peaks", "grove", "ice_spikes", "snowy_beach", "frozen_river");

	static void auditMaps(Map m, Map mv, ContinentGuide g) {
		// window = the zone (d < 0); land = top >= 63
		buildRangeMask(g);
		double[] st = audit(m, g, "pack"), sv = audit(mv, g, "vanilla");
		CHECK("max height <= y300", st[0] <= 300, "pack y" + (int) st[0] + ", vanilla y" + (int) sv[0]);
		CHECK("steep share <= vanilla", st[1] <= sv[1], String.format("pack %.2f%%, vanilla %.2f%% of zone land pairs", st[1], sv[1]));
		CHECK("no mushroom fields", st[2] == 0, (int) st[2] + " samples (vanilla " + (int) sv[2] + ")");
		CHECK("snow below y80 <= vanilla", st[3] <= sv[3], String.format("pack %.2f%%, vanilla %.2f%% of zone land", st[3], sv[3]));
		CHECK("dry ground: savanna + desert < 1%", st[4] < 1, String.format("%.2f%% of %d dry land samples", st[4], (int) st[6]));
		CHECK("zone land: savanna + desert + badlands + jungle < 0.5%", st[7] < 0.5, String.format("pack %.2f%%, vanilla %.2f%%", st[7], sv[7]));
		// card v2 (East European plain + one landmark range, user 11-24)
		CHECK("v2 landmark range top y280-310", st[15] >= 280 && st[15] <= 310, "y" + (int) st[15]);
		CHECK("v2 outside the range (+2 km): max <= y150, p90 <= y110", st[16] <= 150 && st[17] <= 110, "max y" + (int) st[16] + ", p90 y" + (int) st[17]);
		CHECK("v2 mountain + snowcap 2.5-12%", st[9] >= 2.5 && st[9] <= 12, String.format("%.2f%% (vanilla %.2f%%)", st[9], sv[9]));
		CHECK("v2 snowcap >= 1%", st[18] >= 1, String.format("%.2f%% (snowy peaks %d samples)", st[18], (int) st[10]));
		CHECK("v2 >= 85% of mountain + snowcap in the range (+2 km)", st[19] >= 85, String.format("%.1f%%", st[19]));
		CHECK("v2 plains >= 45%", st[5] >= 45, String.format("%.1f%%", st[5]));
		CHECK("v2 steep <= vanilla / 2", st[1] <= sv[1] / 2, String.format("pack %.3f%%, vanilla %.3f%%", st[1], sv[1]));
		CHECK("v2 north forest > south forest, south plains > north plains", st[11] > st[12] && st[14] > st[13],
				String.format("forest N %.1f%% S %.1f%%, plains N %.1f%% S %.1f%%", st[11], st[12], st[13], st[14]));
		CHECK("plains >= 35%", st[5] >= 35, String.format("%.1f%% of zone land (vanilla %.1f%%)", st[5], sv[5]));
	}

	/** {max height, steep %, mushroom samples, snow<80 %, dry hot %, plains %, dry samples} over the zone. */
	static double[] audit(Map m, ContinentGuide g, String label) {
		int wetN = 0, wetLow = 0, wetEdge = 0, windOut = 0, windEdge = 0;
		int hot = 0, wind = 0, swamp = 0, peaks = 0, mntIn = 0, mntAll = 0, snowcapN = 0, rangeMax = -64, outMax = -64;
		List<Integer> outH = new ArrayList<>();
		int outHigh = 0;
		List<Integer> hs = new ArrayList<>();
		List<int[]> ns = new ArrayList<>();   // z, class code
		int land = 0, pairs = 0, steep = 0, mush = 0, snow = 0, dry = 0, dryHot = 0, max = -64;
		TreeMap<String, Integer> cl = new TreeMap<>();
		for (int i = 0; i < m.h.length; i++) {
			int x = m.x(i), z = m.z(i);
			if (TABLE.distance(x, z) >= 0) continue;
			max = Math.max(max, m.h[i]);
			if (m.b[i].equals("mushroom_fields")) mush++;
			if (m.h[i] < 63) continue;
			land++;
			String c = cls(m.b[i]);
			hs.add((int) m.h[i]);
			boolean inRange = inRange(x, z);
			if (inRange) rangeMax = Math.max(rangeMax, m.h[i]); else {
				if (m.h[i] > 150 && label.equals("pack") && outHigh++ < 6) out("   HIGH outside the range at %d %d y%d %s: guideEro %.2f lift %.1f coast %.0f", x, z, m.h[i], m.b[i], g.erosion(x, z), g.lift(x, z), g.coast(x, z));
				outMax = Math.max(outMax, m.h[i]); outH.add((int) m.h[i]); }
			if (c.equals("mountain") || c.equals("snowcap")) { mntAll++; if (inRange) mntIn++; }
			if (c.equals("snowcap")) snowcapN++;
			ns.add(new int[]{z, c.equals("forest") ? 1 : c.equals("plains") ? 2 : 0});
			if (m.b[i].equals("snowy_slopes") || m.b[i].equals("frozen_peaks") || m.b[i].equals("jagged_peaks")) peaks++;
			if (m.b[i].startsWith("windswept") && !m.b[i].contains("savanna")) {
				if (wind++ < 8 && label.equals("pack") && ROUTER != null) {
					var ctx = new DensityFunction.SinglePointContext(x, m.h[i], z);
					var r = ROUTER;
					out("   WIND %s at %d %d y%d: cont %.3f ero %.3f weird %.3f temp %.3f veg %.3f guideEro %.2f inRange %b", m.b[i], x, z, m.h[i],
							r.continents().compute(ctx), r.erosion().compute(ctx), r.ridges().compute(ctx), r.temperature().compute(ctx), r.vegetation().compute(ctx),
							g.erosion(x, z), inRange(x, z));
				}
			}
			if (m.b[i].contains("swamp")) swamp++;
			double ge = g.erosion(x, z);
			if (ge > 0.56) { wetN++; if (m.h[i] < 63) wetLow++; }
			if (ge > 0.40 && ge <= 0.56) wetEdge++;
			if (m.b[i].startsWith("windswept") && !inRange(x, z)) { windOut++; if (ge > 0.40) windEdge++; }
			if (m.b[i].contains("savanna") || m.b[i].contains("desert") || m.b[i].contains("badlands") || m.b[i].contains("jungle")) {
				if (hot++ < 6 && label.equals("pack")) out("   HOT %s at %d %d y%d d %.0f coast %.0f tempBias %.2f vegBias %.2f", m.b[i], x, z, m.h[i], TABLE.distance(x, z), g.coast(x, z), g.tempBias(x, z), g.vegBias(x, z));
			}
			cl.merge(c, 1, Integer::sum);
			if (SNOWY.contains(m.b[i]) && m.h[i] < 80) snow++;
			if (g.vegBias(x, z) < ContinentShaping.DRY) { dry++; if (c.equals("steppe") || c.equals("desert")) dryHot++; }
			int ix = i % m.nx, iz = i / m.nx;
			if (ix + 1 < m.nx && m.h[i + 1] >= 63) { pairs++; if (Math.abs(m.h[i + 1] - m.h[i]) > 1.5 * m.g) steep++; }
			if (iz + 1 < m.nz && m.h[i + m.nx] >= 63) { pairs++; if (Math.abs(m.h[i + m.nx] - m.h[i]) > 1.5 * m.g) steep++; }
		}
		StringBuilder sb = new StringBuilder();
		for (var e : cl.entrySet()) sb.append(String.format(" %s %.1f%%", e.getKey(), e.getValue() * 100.0 / land));
		out("WETLAND %s: wetland %.2f%% of zone land, edge ring %.2f%%, ground below y63 in the wetland %.1f%%; windswept off the range %.2f%% of land, of it at a wetland edge %d of %d",
				label, wetN * 100.0 / Math.max(1, land), wetEdge * 100.0 / Math.max(1, land), wetLow * 100.0 / Math.max(1, wetN), windOut * 100.0 / Math.max(1, land), windEdge, windOut);
		if (label.equals("pack")) CHECK("v2 windswept off the landmark range < 0.05% (incl. wetland edges)", windOut * 100.0 / Math.max(1, land) < 0.05,
				String.format("%.3f%% (%d of %d land samples)", windOut * 100.0 / Math.max(1, land), windOut, land));
		out("AUDIT %s: zone land %d samples; max y%d; classes%s; windswept hills/forest/gravelly %.1f%%, swamp %.1f%%", label, land, max, sb, wind * 100.0 / Math.max(1, land), swamp * 100.0 / Math.max(1, land));
		Collections.sort(hs);
		double p90 = hs.isEmpty() ? 0 : hs.get((int) (hs.size() * 0.9));
		ns.sort(Comparator.comparingInt(q -> q[0]));
		int half = ns.size() / 2;
		double[] fn = new double[4];   // forest N, forest S, plains N, plains S
		for (int k = 0; k < ns.size(); k++) { int c = ns.get(k)[1]; boolean north = k < half;
			if (c == 1) fn[north ? 0 : 1]++; if (c == 2) fn[north ? 2 : 3]++; }
		double hn = Math.max(1, half), hsN = Math.max(1, ns.size() - half);
		double mnt = (cl.getOrDefault("mountain", 0) + cl.getOrDefault("snowcap", 0)) * 100.0 / Math.max(1, land);
		return new double[]{max, steep * 100.0 / Math.max(1, pairs), mush, snow * 100.0 / Math.max(1, land), dryHot * 100.0 / Math.max(1, dry),
				cl.getOrDefault("plains", 0) * 100.0 / Math.max(1, land), dry, hot * 100.0 / Math.max(1, land), p90, mnt, peaks,
				fn[0] * 100 / hn, fn[1] * 100 / hsN, fn[2] * 100 / hn, fn[3] * 100 / hsN,
				rangeMax, outMax, outH.isEmpty() ? 0 : sortedAt(outH, 0.9), snowcapN * 100.0 / Math.max(1, land), mntAll == 0 ? 100 : mntIn * 100.0 / mntAll};
	}

	static int sortedAt(List<Integer> l, double q) {
		List<Integer> c = new ArrayList<>(l);
		Collections.sort(c);
		return c.get((int) (c.size() * q));
	}

	/** v2: the landmark range with 2 km of foothills: guide cells with an erosion target below -0.3, grown by 2 km (chamfer). */
	static boolean[] RANGE_MASK;
	static int RMX, RMZ;
	static double RM_X0, RM_Z0, RM_C;

	static void buildRangeMask(ContinentGuide g) {
		RM_C = g.cell; RM_X0 = g.x0; RM_Z0 = g.z0; RMX = g.nx; RMZ = g.nz;
		int n = RMX * RMZ;
		double[] d = new double[n];
		for (int k = 0; k < RMZ; k++) for (int i = 0; i < RMX; i++)
			d[k * RMX + i] = g.erosion(RM_X0 + (i + 0.5) * RM_C, RM_Z0 + (k + 0.5) * RM_C) < -0.3 ? 0 : 1e9;
		double a = RM_C, b = RM_C * Math.sqrt(2);
		for (int k = 0; k < RMZ; k++) for (int i = 0; i < RMX; i++) {
			int o = k * RMX + i;
			if (i > 0) d[o] = Math.min(d[o], d[o - 1] + a);
			if (k > 0) { d[o] = Math.min(d[o], d[o - RMX] + a); if (i > 0) d[o] = Math.min(d[o], d[o - RMX - 1] + b); if (i < RMX - 1) d[o] = Math.min(d[o], d[o - RMX + 1] + b); }
		}
		for (int k = RMZ - 1; k >= 0; k--) for (int i = RMX - 1; i >= 0; i--) {
			int o = k * RMX + i;
			if (i < RMX - 1) d[o] = Math.min(d[o], d[o + 1] + a);
			if (k < RMZ - 1) { d[o] = Math.min(d[o], d[o + RMX] + a); if (i < RMX - 1) d[o] = Math.min(d[o], d[o + RMX + 1] + b); if (i > 0) d[o] = Math.min(d[o], d[o + RMX - 1] + b); }
		}
		RANGE_MASK = new boolean[n];
		for (int o = 0; o < n; o++) RANGE_MASK[o] = d[o] <= 2000;
	}

	static boolean inRange(double x, double z) {
		if (RANGE_MASK == null) return false;
		int i = (int) Math.floor((x - RM_X0) / RM_C), k = (int) Math.floor((z - RM_Z0) / RM_C);
		return i >= 0 && k >= 0 && i < RMX && k < RMZ && RANGE_MASK[k * RMX + i];
	}

	/** Zone land heights of a map (for the histogram): int count, then shorts. */
	static void dumpHeights(Map m, File f) throws IOException {
		List<Short> l = new ArrayList<>();
		for (int i = 0; i < m.h.length; i++) if (TABLE.distance(m.x(i), m.z(i)) < 0 && m.h[i] >= 63) l.add(m.h[i]);
		try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)))) {
			o.writeInt(l.size());
			for (short v : l) o.writeShort(v);
		}
	}

	/** Card v2 "the look of the landmark range": peaks along the crest, saddles, crest height spread, width ratio, snow share. */
	static void rangeShape(Gen G, ContinentGuide g, long seed, Map m) {
		List<double[]> crest = new ArrayList<>();
		for (double[] mk : ContinentGuideBuilder.build(seed, XS, ZS).landmarks()) if (mk[0] == 3) crest.add(mk);
		int n = crest.size();
		double[] top = new double[n];
		IntStream.range(0, n).parallel().forEach(k -> {
			double[] c = crest.get(k);
			int best = -64, r = 128;                                   // the crest line itself (a wide max hides the saddles)
			for (int dx = -r; dx <= r; dx += 32) for (int dz = -r; dz <= r; dz += 32) best = Math.max(best, G.top((int) c[1] + dx, (int) c[2] + dz));
			top[k] = best;
		});
		// peaks: local maxima over +-3 crest points at y260+, separated by a saddle at least 40 lower than the lower peak
		List<Integer> peaks = new ArrayList<>();
		for (int k = 0; k < n; k++) {
			if (top[k] < 260) continue;
			boolean max = true;
			for (int j = Math.max(0, k - 3); j <= Math.min(n - 1, k + 3); j++) if (top[j] > top[k] || (top[j] == top[k] && j < k)) max = false;
			if (max) peaks.add(k);
		}
		int good = peaks.isEmpty() ? 0 : 1, saddleMin = 999;
		for (int q = 1; q < peaks.size(); q++) {
			int a = peaks.get(q - 1), b = peaks.get(q);
			double sad = 1e9;
			for (int j = a; j <= b; j++) sad = Math.min(sad, top[j]);
			double drop = Math.min(top[a], top[b]) - sad;
			saddleMin = (int) Math.min(saddleMin, drop);
			if (drop >= 40) good++;
		}
		double mean = 0, var = 0;
		for (double t : top) mean += t / n;
		for (double t : top) var += (t - mean) * (t - mean) / n;
		// width across the crest: guide erosion below -0.3 (the mountain core), measured perpendicular to the crest
		double wmax = 0, wmin = 1e9;
		for (int k = 1; k + 1 < n; k++) {
			double[] a = crest.get(k - 1), b = crest.get(k + 1), c = crest.get(k);
			double ex = b[1] - a[1], ez = b[2] - a[2], l = Math.hypot(ex, ez), px = -ez / l, pz = ex / l;
			int w = 0;
			for (int side = -1; side <= 1; side += 2)
				for (int d = 0; d < 6000; d += 32) { if (g.erosion(c[1] + side * px * d, c[2] + side * pz * d) >= -0.3) break; w += 32; }
			if (w > 0) { wmax = Math.max(wmax, w); wmin = Math.min(wmin, w); }
		}
		int core = 0, snow = 0;
		for (int i = 0; i < m.h.length; i++) {
			if (g.erosion(m.x(i), m.z(i)) >= -0.3 || m.h[i] < 63) continue;
			core++;
			if (m.b[i].equals("snowy_slopes") || m.b[i].equals("frozen_peaks") || m.b[i].equals("jagged_peaks")) snow++;
		}
		StringBuilder prof = new StringBuilder();
		for (int k = 0; k < n; k += 2) prof.append((int) top[k]).append(' ');
		out("RANGE crest profile (every ~%d blocks): %s", n > 1 ? (int) Math.hypot(crest.get(1)[1] - crest.get(0)[1], crest.get(1)[2] - crest.get(0)[2]) * 2 : 0, prof);
		CHECK("range: >= 3 peaks over y260 with saddles >= 40 lower", good >= 3, peaks.size() + " peaks over y260, " + good + " counted; smallest saddle drop " + saddleMin);
		CHECK("range: crest height std >= 20", Math.sqrt(var) >= 20, String.format("%.1f", Math.sqrt(var)));
		CHECK("range: width max / min >= 1.6", wmin < 1e9 && wmax / wmin >= 1.6, String.format("%.0f / %.0f = %.2f", wmax, wmin, wmax / wmin));
		CHECK("range: snowy peaks <= half of the range area", snow * 2 <= core, String.format("%.1f%% of %d range samples", snow * 100.0 / Math.max(1, core), core));
	}

	/** v2: the watershed ridge (landmarks kind 1 and the belt) against the plains: median top on the crest vs zone land median. */
	static void ridgeReport(Gen G, ContinentGuide g, long seed, Map m) {
		List<Integer> land = new ArrayList<>();
		for (int i = 0; i < m.h.length; i++) if (TABLE.distance(m.x(i), m.z(i)) < -1000 && m.h[i] >= 63) land.add((int) m.h[i]);
		Collections.sort(land);
		StringBuilder sb = new StringBuilder();
		for (double[] mk : ContinentGuideBuilder.build(seed, XS, ZS).landmarks()) {
			if (mk[0] != 1) continue;
			List<Integer> t = new ArrayList<>();
			for (int dx = -200; dx <= 200; dx += 40) for (int dz = -200; dz <= 200; dz += 40) t.add(G.top((int) mk[1] + dx, (int) mk[2] + dz));
			Collections.sort(t);
			sb.append(String.format(" crest at %.0f %.0f: median y%d max y%d;", mk[1], mk[2], t.get(t.size() / 2), t.get(t.size() - 1)));
		}
		// the crest itself: guide erosion at the ridge value and lift near the ridge's full lift (tableland and range excluded)
		List<Integer> crestH = new ArrayList<>();
		for (int i = 0; i < m.h.length; i++) {
			double ge = g.erosion(m.x(i), m.z(i)), lf = g.lift(m.x(i), m.z(i));
			if (Math.abs(ge - ContinentGuideBuilder.HILL_ERO) < 0.06 && lf >= 0.85 * ContinentGuideBuilder.HILL_LIFT && lf <= ContinentGuideBuilder.HILL_LIFT + 3 && m.h[i] >= 63)
				crestH.add((int) m.h[i]);
		}
		Collections.sort(crestH);
		int lm = land.isEmpty() ? 0 : land.get(land.size() / 2), cm = crestH.isEmpty() ? 0 : crestH.get(crestH.size() / 2);
		out("RIDGE zone land median y%d; ridge crest samples %d, median y%d (+%d);%s", lm, crestH.size(), cm, cm - lm, sb);
	}

	// ------------------------------------------------------------ 3D check
	static int topOf(NoiseColumn c) {
		int t = 319;
		while (t > -64 && c.getBlock(t).isAir()) t--;
		return t;
	}

	static void columns(Gen G, ContinentGuide g, int want) {
		Random rnd = new Random(7);
		List<int[]> pts = new ArrayList<>();
		while (pts.size() < want * 3) {
			int x = (int) (g.x0 + rnd.nextDouble() * g.nx * g.cell), z = (int) (g.z0 + rnd.nextDouble() * g.nz * g.cell);
			if (TABLE.distance(x, z) < 0 && g.coast(x, z) > 50) pts.add(new int[]{x, z});
		}
		AtomicInteger removedCaps = new AtomicInteger(), pits = new AtomicInteger();
		AtomicInteger land = new AtomicInteger(), expo = new AtomicInteger(), expoAfter = new AtomicInteger(), filled = new AtomicInteger();
		List<String> examples = Collections.synchronizedList(new ArrayList<>());
		IntStream.range(0, pts.size()).parallel().forEach(i -> {
			if (land.get() >= want) return;
			int x = pts.get(i)[0], z = pts.get(i)[1];
			NoiseColumn col = G.gen.getBaseColumn(x, z, H, G.rs);
			int top = topOf(col);
			if (top < 63 || !col.getBlock(top).getFluidState().isEmpty()) return;
			if (land.incrementAndGet() > want) return;
			int[] tops = new int[4];
			int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
			for (int q = 0; q < 4; q++) tops[q] = topOf(G.gen.getBaseColumn(x + nb[q][0], z + nb[q][1], H, G.rs));
			int minTop = Math.min(Math.min(tops[0], tops[1]), Math.min(tops[2], tops[3]));
			BlockState[] s = new BlockState[384];
			int[] rem = new int[1];
			for (int y = -64; y < 320; y++) s[y + 64] = col.getBlock(y);
			if (exposed(s, top, minTop)) expo.incrementAndGet();
			boolean f = GapFill.fillColumn(new GapFill.Column() {
				public boolean air(int y) { return s[y + 64].isAir(); }
				public boolean fillable(int y) { return !s[y + 64].isAir() && s[y + 64].getFluidState().isEmpty(); }
				public void copy(int from, int y) { s[y + 64] = s[from + 64]; }
				public void clear(int y) { s[y + 64] = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(); }
				public int neighbourMinTop() { return minTop; }
			}, top, -64, rem);
			if (f) filled.incrementAndGet();
			if (rem[0] > 0) {
				removedCaps.incrementAndGet();
				int t3 = top;
				while (t3 > -64 && s[t3 + 64].isAir()) t3--;
				if (t3 < minTop - 2) pits.incrementAndGet();          // lower than every neighbour by more than 2: a pit
			}
			int top2 = top;
			while (top2 > -64 && s[top2 + 64].isAir()) top2--;
			if (exposed(s, top2, minTop)) {
				expoAfter.incrementAndGet();
				if (examples.size() < 5) examples.add(x + " " + z + " top " + top + " neighbours " + Arrays.toString(tops));
			}
		});
		int n = Math.min(want, land.get());
		out("COLUMNS zone land %d: exposed overhang/floating before fill %d (%.2f%%), after %d; columns with a gap filled %d", n, expo.get(),
				expo.get() * 100.0 / n, expoAfter.get(), filled.get());
		out("COLUMNS thin caps removed in %d columns; of them left lower than all four neighbours by > 2 (a pit): %d", removedCaps.get(), pits.get());
		for (String e : examples) out("   EXPOSED after fill at %s", e);
		CHECK("no visible floating rock after the gap fill (>= 10000 columns)", n >= 10000 && expoAfter.get() == 0, n + " columns, " + expoAfter.get() + " exposed");
	}

	/** Card 4: rock with >= 2 air under it above y63, and some neighbour's surface lower than the top of that air. */
	static boolean exposed(BlockState[] s, int top, int minTop) {
		int run = 0;
		for (int y = top - 1; y > 63; y--) {
			if (s[y + 64].isAir()) run++;
			else { if (run >= 2 && y + run > minTop) return true; run = 0; }
		}
		return false;
	}

	// ------------------------------------------------------------ rivers
	static void rivers(Gen G, ContinentGuide g) {
		int np = g.riverPoints(), reaches = g.reaches();
		int sharp = 0, rising = 0, above70 = 0;
		for (int r = 0; r < reaches; r++) {
			int s = g.reachStart(r), e = g.reachEnd(r);
			for (int i = s + 1; i < e; i++) if (g.pointLevel(i) > g.pointLevel(i - 1)) rising++;
			for (int i = s + 1; i + 1 < e; i++) {
				double ax = g.pointX(i) - g.pointX(i - 1), az = g.pointZ(i) - g.pointZ(i - 1), bx = g.pointX(i + 1) - g.pointX(i), bz = g.pointZ(i + 1) - g.pointZ(i);
				double la = Math.hypot(ax, az), lb = Math.hypot(bx, bz);
				if (la <= 1 || lb <= 1 || la >= 8 || lb >= 8) continue;
				double cos = (ax * bx + az * bz) / (la * lb);
				if (cos < 0) sharp++;
			}
		}
		for (int i = 0; i < np; i++) if (g.pointLevel(i) > 70) above70++;
		float maxL = 0;
		for (int i = 0; i < np; i++) maxL = Math.max(maxL, g.pointLevel(i));
		out("RIVERS %d points in %d reaches; water level up to y%.0f", np, reaches, maxL);
		CHECK("turns > 90 deg within a reach <= 5", sharp <= 5, sharp + "");
		CHECK("water level never rises downstream", rising == 0, rising + " rising steps");
		{
			int high = 0, falls8 = 0;
			for (int r = 0; r < reaches; r++) {
				double len80 = 0;
				for (int i = g.reachStart(r) + 1; i < g.reachEnd(r); i++) {
					if (g.pointLevel(i) > 80 && g.pointLevel(i - 1) > 80) len80 += Math.hypot(g.pointX(i) - g.pointX(i - 1), g.pointZ(i) - g.pointZ(i - 1));
					if (g.pointLevel(i - 1) - g.pointLevel(i) >= 8) {
						falls8++;
						out("   FALL %.0f blocks at %.0f %.0f, %.0f blocks from the guide coast", g.pointLevel(i - 1) - g.pointLevel(i), g.pointX(i), g.pointZ(i), g.coast(g.pointX(i), g.pointZ(i)));
					}
				}
				if (len80 >= 1000) high++;
			}
			out("REPORT rivers with water above y80 for >= 1 km: %d; falls >= 8 blocks: %d", high, falls8);
		}
		CHECK("river points above y70 >= 30%", above70 * 100.0 / np >= 30, String.format("%.1f%%", above70 * 100.0 / np));
		// every river point: the ground under it below the water (the channel is one continuous cut), and the banks
		AtomicInteger chan = new AtomicInteger(), dry = new AtomicInteger(), bankN = new AtomicInteger(), bankLow = new AtomicInteger();
		List<String> ex = Collections.synchronizedList(new ArrayList<>());
		IntStream.range(0, np).parallel().forEach(i -> {
			double[] r = new double[3];
			int x = (int) Math.floor(g.pointX(i)), z = (int) Math.floor(g.pointZ(i));
			if (!g.river(x, z, r) || r[0] >= r[1] / 2) return;
			if (TABLE.distance(x, z) >= -ZONE_INNER) return;
			int wl = (int) Math.max(63, r[2]);
			chan.incrementAndGet();
			int t = G.top(x, z);
			if (t >= wl) { dry.incrementAndGet(); if (ex.size() < 6) ex.add("channel " + x + " " + z + " top " + t + " water " + wl); }
			if (i % 4 != 0 || wl <= 63) return;
			int k = Math.min(i + 1, np - 1), j = Math.max(i - 1, 0);
			double hx = g.pointX(k) - g.pointX(j), hz = g.pointZ(k) - g.pointZ(j), hl = Math.hypot(hx, hz);
			if (hl < 1e-6) return;
			double px = -hz / hl, pz = hx / hl;
			for (int side = -1; side <= 1; side += 2)
				for (double off = 0.5; off <= 2.0; off += 1.5) {
					double d = r[1] / 2 + off;
					int bx = (int) Math.floor(g.pointX(i) + side * px * d), bz = (int) Math.floor(g.pointZ(i) + side * pz * d);
					double[] r2 = new double[3];
					if (g.river(bx, bz, r2) && r2[0] < r2[1] / 2) continue;     // another channel (confluence)
					if (!g.river(bx, bz, r2) || r2[0] > r2[1] / 2 + 2.0 || r2[2] <= 63) continue;
					bankN.incrementAndGet();
					int bt = G.top(bx, bz);
					if (bt < (int) r2[2]) { bankLow.incrementAndGet(); if (ex.size() < 12) ex.add("bank " + bx + " " + bz + " top " + bt + " water " + (int) r2[2]); }
				}
		});
		for (String e : ex) out("   %s", e);
		CHECK("channel ground below the water at every river point", dry.get() == 0, chan.get() + " points, " + dry.get() + " not below");
		CHECK("banks within 2 blocks not below the water", bankLow.get() == 0, bankN.get() + " bank columns, " + bankLow.get() + " lower");
	}

	/** River points closer than this to the border are in the sea band (not checked as channels). */
	static final double ZONE_INNER = 256;

	static int[] biggestDrop(ContinentGuide g) {
		float best = 0;
		int bi = -1;
		for (int r = 0; r < g.reaches(); r++)
			for (int i = g.reachStart(r) + 1; i < g.reachEnd(r); i++) {
				float d = g.pointLevel(i - 1) - g.pointLevel(i);
				if (d > best) { best = d; bi = i; }
			}
		return bi < 0 ? null : new int[]{(int) g.pointX(bi), (int) g.pointZ(bi)};
	}

	static int[] plainsRiver(ContinentGuide g) {
		for (int i = g.riverPoints() / 3; i < g.riverPoints(); i += 50) {
			double x = g.pointX(i), z = g.pointZ(i);
			if (g.erosion(x, z) > 0.3 && g.lift(x, z) < 1 && g.pointLevel(i) > 63 && TABLE.distance(x, z) < -1500) return new int[]{(int) x, (int) z};
		}
		return null;
	}

	/** Card 4: in the 4-block local map every river is one continuous line: each river point in the window falls in a wet cell. */
	static void localRivers(Map m, ContinentGuide g, String tag) {
		int pts = 0, gaps = 0;
		double[] r = new double[3];
		for (int i = 0; i < g.riverPoints(); i++) {
			double x = g.pointX(i), z = g.pointZ(i);
			int ix = (int) Math.round((x - m.x0) / m.g), iz = (int) Math.round((z - m.z0) / m.g);
			if (ix < 0 || iz < 0 || ix >= m.nx || iz >= m.nz) continue;
			if (g.pointWidth(i) < m.g) continue;           // narrower than a sample: the per-point check covers it
			int k = iz * m.nx + ix;
			if (!g.river(m.x(k), m.z(k), r) || r[0] >= r[1] / 2) continue;
			pts++;
			if (m.h[k] >= Math.max(63, (int) r[2])) gaps++;
		}
		CHECK("local map " + tag + ": rivers continuous", pts > 0 && gaps == 0, pts + " river samples, " + gaps + " dry");
	}

	// ------------------------------------------------------------ images
	static void render(Map m, ContinentGuide g, File f, boolean rivers) throws IOException {
		BufferedImage im = new BufferedImage(m.nx, m.nz, BufferedImage.TYPE_INT_RGB);
		double[] r = new double[3];
		for (int iz = 0; iz < m.nz; iz++)
			for (int ix = 0; ix < m.nx; ix++) {
				int i = iz * m.nx + ix, h = m.h[i];
				int c;
				if (h < 63) { int d = Math.max(0, Math.min(60, 63 - h)); c = rgb(40, 90 - d, 170 - d); }
				else {
					c = switch (cls(m.b[i])) {
						case "plains" -> rgb(150, 190, 100);
						case "forest" -> rgb(60, 120, 60);
						case "taiga" -> rgb(70, 110, 90);
						case "mountain" -> rgb(140, 130, 120);
						case "snowcap", "snowplain" -> rgb(235, 235, 245);
						case "steppe" -> rgb(200, 180, 90);
						case "desert" -> rgb(230, 210, 140);
						case "marsh" -> rgb(90, 120, 80);
						case "beach" -> rgb(220, 210, 160);
						case "river" -> rgb(80, 120, 200);
						default -> rgb(150, 190, 100);
					};
					int hw = ix > 0 ? m.h[i - 1] : h, hn = iz > 0 ? m.h[i - m.nx] : h;
					double shade = 1 + Math.max(-0.45, Math.min(0.45, ((h - hw) + (h - hn)) * 0.6 / m.g * 0.5)) + (h - 100) / 600.0;
					c = scale(c, shade);
				}
				if (rivers && g.river(m.x(i), m.z(i), r) && r[0] < Math.max(r[1] / 2, m.g * 0.6)) {
					double t = Math.max(0, Math.min(1, (r[2] - 63) / 50));
					c = rgb((int) (30 + 200 * t), (int) (80 + 60 * (1 - t)), (int) (230 - 150 * t));
				}
				if (Math.abs(TABLE.distance(m.x(i), m.z(i))) < m.g * 0.7) c = rgb(255, 0, 0);
				im.setRGB(ix, iz, c);
			}
		ImageIO.write(im, "png", f);
		out("wrote %s", f);
	}

	static int rgb(int r, int g, int b) {
		return (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | Math.max(0, Math.min(255, b));
	}

	static int scale(int c, double s) {
		return rgb((int) (((c >> 16) & 255) * s), (int) (((c >> 8) & 255) * s), (int) ((c & 255) * s));
	}

	// ------------------------------------------------------------ container comparison
	/** tsv lines "x z top" (pack world) from the real game: compared column by column with the offline pack generator. */
	static void cmp(long seed, File dir, String tsv, Gen Z, Gen V) throws Exception {
		ContinentGuide g;
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(new File(dir, "guide.bin"))))) { g = ContinentGuide.read(in); }
		ContinentTerrain.set(g);
		List<int[]> rows = new ArrayList<>();
		List<String> bio = new ArrayList<>();
		try (BufferedReader br = new BufferedReader(new FileReader(tsv))) {
			for (String l; (l = br.readLine()) != null; ) {
				String[] p = l.trim().split("\\s+");
				if (p.length >= 3 && !p[0].startsWith("#")) { rows.add(new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])}); bio.add(p.length > 3 ? p[3] : null); }
			}
		}
		AtomicInteger diff = new AtomicInteger(), bdiff = new AtomicInteger(), bn = new AtomicInteger(), inZone = new AtomicInteger();
		IntStream.range(0, rows.size()).parallel().forEach(i -> { int[] q = rows.get(i); int zt = Z.top(q[0], q[1]); if (zt != q[2] && diff.incrementAndGet() <= 14)
				out("  DIFF %d %d real y%d offline y%d d %.0f slide %.1f nearRiver %b", q[0], q[1], q[2], zt, TABLE.distance(q[0], q[1]), g.slide(q[0], q[1]), g.nearRiver(q[0], q[1]));
			if (bio.get(i) != null) { bn.incrementAndGet(); if (TABLE.distance(q[0], q[1]) < 0) inZone.incrementAndGet();
				if (!Z.biome(q[0], q[2], q[1]).equals(bio.get(i))) bdiff.incrementAndGet(); } });
		CHECK("real game = offline column heights", diff.get() == 0, rows.size() + " columns, " + diff.get() + " differ");
		if (bn.get() > 0) CHECK("real game = offline biomes", bdiff.get() == 0, bn.get() + " columns (" + inZone.get() + " in the zone), " + bdiff.get() + " differ");
	}
}
