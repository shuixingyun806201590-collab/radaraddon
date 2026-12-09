import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightCapture;
import com.yourname.radaraddon.worldgen.continent.ContinentField;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.continent.ContinentRouterReview;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import com.yourname.radaraddon.worldgen.continent.ContinentWorldOverlay;
import com.yourname.radaraddon.worldgen.continent.ContinentTransitionSampler;
import com.yourname.radaraddon.worldgen.continent.ContinentRegionDensity;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.ZoneFieldFunction;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Production router gate + queued ship worker on the genuine Minecraft 1.20.1 generator. No live level/Forge launch. */
public final class TerrainWorkerCheck {
	private static int checks;
	private static Method review;

	public static void main(String[] args) throws Exception {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		long seed = 12345;
		ContinentGuide guide;
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[0]))))) {
			guide = ContinentGuide.read(in);
		}
		var shape = CampaignSingleZone.shape(seed);
		double[] xs = shape.xs(), zs = shape.zs();
		ZoneDistanceTable table = ZoneDistanceTable.build(xs, zs, (x, z) -> CampaignSingleZone.signedDistance(xs, zs, x, z));
		check(guide != null && guide.matches(seed, xs, zs), "guide matches real world seed and polygon");
		ZoneTerrain.set(table); ContinentTerrain.set(guide);
		var continent = ContinentBench.gen(seed, true);
		var noises = ContinentBench.VANILLA.lookupOrThrow(Registries.NOISE);
		var vanilla = ContinentBench.gen(seed, false);
		Object owner = new Object();
		TerrainWorldSnapshot.begin(owner, seed);
		TerrainWorldSnapshot.publish(owner, seed, table, guide, xs, zs);
		TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(owner, seed);
		review = AmmoVanillaHeightCapture.class.getDeclaredMethod("reviewedRouter", NoiseRouter.class, TerrainWorldSnapshot.class);
		review.setAccessible(true);
		check(accepted(vanilla.rs().router(), null), "plain vanilla still accepted without campaign state");
		check(!accepted(continent.rs().router(), null), "continent router refused without a world snapshot");
		Object reviewed = review.invoke(null, continent.rs().router(), snapshot);
		check(reviewed != null, "active continent router accepted");
		Field uses = reviewed.getClass().getDeclaredField("usesTerrain"); uses.setAccessible(true);
		check(uses.getBoolean(reviewed), "accepted router requests bound terrain inputs");
		var regionalSampler = new ContinentTransitionSampler(vanilla.gen().generatorSettings().value(),
				continent.gen().generatorSettings().value(), vanilla.bs(), noises, seed, snapshot);
		var regionalSettings = ContinentWorldOverlay.combine(vanilla.gen().generatorSettings().value(),
				continent.gen().generatorSettings().value(), regionalSampler);
		var regionalState = RandomState.create(regionalSettings, noises, seed);
		check(accepted(regionalState.router(), snapshot), "regional graph and private marker gates accepted for their own snapshot");
		check(!accepted(regionalState.router(), null), "regional graph rejected without its captured snapshot");
		check(!accepted(withFinal(vanilla.rs().router(), new ContinentRegionDensity(new TerrainUnknownDensity(),
				continent.rs().router().finalDensity(), regionalSampler, ContinentRegionDensity.Mode.FINAL)), snapshot),
				"regional wrapper cannot hide an unreviewed outer child");
		check(!accepted(withFinal(vanilla.rs().router(), new ContinentField(ContinentField.Role.FINAL, new TerrainUnknownDensity())), snapshot),
				"unknown child cannot hide inside a reviewed continent wrapper");
		check(!accepted(withFinal(vanilla.rs().router(), new TerrainUnknownDensity()), snapshot), "third-party density remains rejected");
		check(!ContinentRouterReview.containsFinal(vanilla.rs().router().finalDensity()), "vanilla/custom preset without FINAL cannot activate continent features");
		check(ContinentRouterReview.containsFinal(continent.rs().router().finalDensity()), "actual continent FINAL detected");
		check(!ContinentRouterReview.containsFinal(new ContinentField(ContinentField.Role.CONTINENTS, DensityFunctions.constant(0))),
				"continentalness alone cannot enable river water features");
		check(ContinentRouterReview.containsFinal(DensityFunctions.interpolated(new ContinentField(ContinentField.Role.FINAL,
				DensityFunctions.constant(0)))), "FINAL below a vanilla marker detected");
		check(!ContinentRouterReview.containsFinal(null), "missing final density stays unsupported");
		Object legacyOwner = new Object();
		TerrainWorldSnapshot.begin(legacyOwner, seed);
		TerrainWorldSnapshot.publish(legacyOwner, seed, table, null, xs, zs);
		TerrainWorldSnapshot legacy = TerrainWorldSnapshot.capture(legacyOwner, seed);
		check(accepted(withFinal(vanilla.rs().router(), new ZoneFieldFunction(ZoneFieldFunction.Role.OFFSET,
				DensityFunctions.constant(0))), legacy), "reviewed legacy density accepted with matching table");
		check(!accepted(continent.rs().router(), legacy), "legacy-only table cannot substitute for continent guide");
		check(!accepted(continent.rs().router(), snapshot), "stale old-world snapshot cannot pass router gate");
		check(!accepted(regionalState.router(), snapshot), "old regional sampler rejected after world changes");

		Object workerOwner = new Object();
		TerrainWorldSnapshot.begin(workerOwner, seed);
		TerrainWorldSnapshot.publish(workerOwner, seed, table, guide, xs, zs);
		TerrainWorldSnapshot workerState = TerrainWorldSnapshot.capture(workerOwner, seed);
		var workerSampler = new ContinentTransitionSampler(vanilla.gen().generatorSettings().value(),
				continent.gen().generatorSettings().value(), vanilla.bs(), noises, seed, workerState);
		var workerSettings = Holder.direct(ContinentWorldOverlay.combine(vanilla.gen().generatorSettings().value(),
				continent.gen().generatorSettings().value(), workerSampler));
		var workerGenerator = new NoiseBasedChunkGenerator(vanilla.bs(), workerSettings);
		var workerRandom = RandomState.create(workerSettings.value(), noises, seed);
		check(workerState.guideFingerprint() == snapshot.guideFingerprint(), "guide fingerprint is stable across owner/epoch changes");
		check(legacy.guideFingerprint() == 0L, "no guide has zero guide checksum");
		List<int[]> points = new ArrayList<>();
		for (int k = 0; k < guide.riverPoints() && points.size() < 8; k += 200)
			points.add(new int[]{Math.round(guide.pointX(k)), Math.round(guide.pointZ(k))});
		for (int x = -22945; x <= -22433; x += 256) points.add(new int[]{x, 13142});
		points.add(new int[]{0, 0});
		points.add(new int[]{-33175, 3825});
		points.add(new int[]{-32781, 2761});
		List<int[]> expected = new ArrayList<>();
		for (int[] point : points) expected.add(new int[]{point[0], point[1],
				workerGenerator.getBaseHeight(point[0], point[1], Heightmap.Types.OCEAN_FLOOR_WG, ContinentBench.H, workerRandom),
				workerGenerator.getBaseHeight(point[0], point[1], Heightmap.Types.WORLD_SURFACE_WG, ContinentBench.H, workerRandom)});

		Class<?> captureType = Class.forName("com.yourname.radaraddon.ai.ship.ShipDepthCapture");
		Constructor<?> constructor = captureType.getDeclaredConstructor(int.class, BiomeSource.class, Holder.class,
				HolderGetter.class, long.class, LevelHeightAccessor.class, TerrainWorldSnapshot.class);
		constructor.setAccessible(true);
		Object capture = constructor.newInstance(31001, vanilla.bs(), workerSettings, noises,
				seed, ContinentBench.H, workerState);
		Class<?> workerType = Class.forName("com.yourname.radaraddon.ai.ship.ShipDepthWorker");
		Field capturesField = workerType.getDeclaredField("CAPTURES"); capturesField.setAccessible(true);
		@SuppressWarnings("unchecked") Map<Integer, Object> captures = (Map<Integer, Object>) capturesField.get(null);
		captures.put(31001, capture);
		Method offer = workerType.getDeclaredMethod("offer", int.class, int.class, int.class, int.class); offer.setAccessible(true);
		Method poll = workerType.getDeclaredMethod("poll"); poll.setAccessible(true);
		Class<?> jobType = Class.forName("com.yourname.radaraddon.ai.ship.ShipDepthJob");
		Field height = jobType.getDeclaredField("height"); height.setAccessible(true);
		// Exercise the actual queue and production worker; the raw global inputs are deliberately unavailable.
		ZoneTerrain.set(null); ContinentTerrain.set(null);
		try {
			for (int[] point : expected) {
				for (int kind = 0; kind <= 1; kind++) {
					check((Boolean) offer.invoke(null, 31001, point[0], point[1], kind), "ship probe queued");
					Object job = await(poll);
					check(height.getDouble(job) == point[2 + kind], "ship/air worker matches native column with captured terrain");
				}
			}
			TerrainWorldSnapshot.begin(owner, seed);
			TerrainWorldSnapshot.publish(owner, seed, null, null);
			check((Boolean) offer.invoke(null, 31001, points.get(0)[0], points.get(0)[1], 0), "stale probe queued");
			check(Double.isNaN(height.getDouble(await(poll))), "stale ship worker returns NaN instead of another world's terrain");
			captures.remove(31001);
			check((Boolean) offer.invoke(null, 31001, 0, 0, 0), "forgotten probe queued");
			check(Double.isNaN(height.getDouble(await(poll))), "forgotten capture returns NaN");
		} finally {
			Field threadField = workerType.getDeclaredField("thread"); threadField.setAccessible(true);
			Thread thread = (Thread) threadField.get(null);
			if (thread != null) { thread.interrupt(); thread.join(3000); }
			TerrainWorldSnapshot.end(owner);
			TerrainWorldSnapshot.end(workerOwner);
		}
		System.out.println("TerrainWorkerCheck PASS " + checks + " real-Minecraft router/ship-worker checks; columns=" + expected.size() * 2);
	}

	private static Object await(Method poll) throws Exception {
		long until = System.nanoTime() + 10_000_000_000L;
		Object result;
		while ((result = poll.invoke(null)) == null) {
			if (System.nanoTime() > until) throw new AssertionError("ship probe timed out");
			Thread.sleep(1);
		}
		return result;
	}

	private static boolean accepted(NoiseRouter router, TerrainWorldSnapshot snapshot) throws Exception {
		return review.invoke(null, router, snapshot) != null;
	}

	private static NoiseRouter withFinal(NoiseRouter r, DensityFunction density) {
		return new NoiseRouter(r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
				r.temperature(), r.vegetation(), r.continents(), r.erosion(), r.depth(), r.ridges(), r.initialDensityWithoutJaggedness(),
				density, r.veinToggle(), r.veinRidged(), r.veinGap());
	}

	private static void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
		checks++;
	}
}

/** An intentionally unreviewed third-party density used only to verify rejection, never as terrain truth. */
final class TerrainUnknownDensity implements DensityFunction {
	public double compute(FunctionContext context) { return 0; }
	public void fillArray(double[] values, ContextProvider provider) { provider.fillAllDirectly(values, this); }
	public DensityFunction mapAll(Visitor visitor) { return visitor.apply(this); }
	public double minValue() { return 0; }
	public double maxValue() { return 0; }
	public KeyDispatchDataCodec<? extends DensityFunction> codec() { throw new UnsupportedOperationException("test density"); }
}
