import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.campaign.road.RoadArea;
import com.yourname.radaraddon.campaign.road.RoadTerrain;
import com.yourname.radaraddon.dhground.DhGroundContinent;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightColumn;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Actual TERR2 bridge and detached projectile column versus Minecraft's genuine 1.20.1 noise generator.
 * Uses the repository's existing ContinentBench registry binding (not a replacement noise/game implementation).
 * Does not claim to run Forge feature placement, mixin injection, renderer or a complete game server. */
public final class ContinentProductionReview {
    private static int checks;
    private static void require(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static ContinentGuide read(Path path) throws Exception {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
            return ContinentGuide.read(in);
        }
    }

    private static RoadTerrain road(ContinentBench.Gen gen, net.minecraft.core.HolderGetter<?> noises,
                                    TerrainWorldSnapshot snapshot) throws Exception {
        // The capture gate needs a live server and is not part of this offline harness. Invoke the unchanged production
        // constructor with real immutable Minecraft inputs, so all column/scope/water methods below are the real code.
        var type = Class.forName("com.yourname.radaraddon.campaign.CampaignRoadNoise");
        var constructor = type.getDeclaredConstructor(net.minecraft.world.level.biome.BiomeSource.class,
                net.minecraft.core.Holder.class, net.minecraft.core.HolderGetter.class, long.class,
                net.minecraft.world.level.LevelHeightAccessor.class, RoadArea.class, Thread.class,
                TerrainWorldSnapshot.class);
        constructor.setAccessible(true);
        return (RoadTerrain) constructor.newInstance(gen.bs(), gen.gen().generatorSettings(), noises, 12345L,
                ContinentBench.H, RoadArea.open(), Thread.currentThread(), snapshot);
    }

    private static int[] nativeColumn(ContinentBench.Gen gen, ContinentGuide guide, int x, int z, int floor) {
        int surface = gen.gen().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ContinentBench.H, gen.rs());
        double[] r = new double[3];
        if (guide.river(x, z, r) && r[0] < r[1] / 2) surface = Math.max(surface, (int) Math.floor(Math.max(63, r[2])) + 1);
        return new int[]{x, z, floor, surface};
    }

    public static void main(String[] args) throws Exception {
        long seed = 12345;
        Path guidePath = Path.of(args[0]);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var shape = CampaignSingleZone.shape(seed);
        double[] xs = shape.xs(), zs = shape.zs();
        ZoneDistanceTable table = ZoneDistanceTable.build(xs, zs,
                (x, z) -> CampaignSingleZone.signedDistance(xs, zs, x, z));
        ContinentGuide guide = read(guidePath);
        require(guide != null && guide.matches(seed, xs, zs), "real benchmark guide does not match this seed/zone");
        ZoneTerrain.set(table);
        ContinentTerrain.set(guide);
        var gen = ContinentBench.gen(seed, true);
        var noises = ContinentBench.VANILLA.lookupOrThrow(Registries.NOISE);
        Object owner = new Object();
        TerrainWorldSnapshot.begin(owner, seed);
        TerrainWorldSnapshot.publish(owner, seed, table, guide, xs, zs);
        TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(owner, seed);
        DhGroundContinent bridge = new DhGroundContinent(snapshot, true, gen.rs().router().finalDensity());
        require(bridge.active(), "real TERR2 router was not detected");
        require(!new DhGroundContinent(snapshot, false, gen.rs().router().finalDensity()).active(),
                "continent predictor escaped the overworld");
        var vanilla = ContinentBench.gen(seed, false);
        require(!new DhGroundContinent(snapshot, true, vanilla.rs().router().finalDensity()).active(),
                "a guide alone invented continent terrain for a vanilla router");

        List<int[]> columns = new ArrayList<>();
        int riverSamples = 0, elevated = 0, banks = 0;
        double[] river = new double[3];
        for (int k = 0; k < guide.riverPoints(); k += 97) {
            int x = Math.round(guide.pointX(k)), z = Math.round(guide.pointZ(k));
            int bed = bridge.channelBed(x, z);
            if (bed == DhGroundTile.NONE) continue;
            int actual = gen.top(x, z);
            require(bed == actual, "actual channel mismatch at " + x + "," + z + ": bridge=" + bed + " native=" + actual);
            require(guide.river(x, z, river), "channel disappeared from real guide");
            int water = (int) Math.floor(Math.max(63, river[2]));
            require(bridge.riverWater(x, z) == water && water > bed, "channel water convention mismatch");
            require(bridge.refine(x, z), "real continent channel escaped mandatory refinement");
            riverSamples++;
            if (water > 63) elevated++;
            if (columns.size() < 24) columns.add(nativeColumn(gen, guide, x, z, actual + 1));
            // Offset candidate bank columns. Native terrain must remain at least as high as the bank's lower bound.
            int bx = x + Math.max(2, (int) Math.ceil(river[1] / 2) + 2);
            if (guide.river(bx, z, river) && river[0] >= river[1] / 2 && river[2] > 63) {
                int nativeBank = gen.top(bx, z);
                require(bridge.bankTop(bx, z, nativeBank) == nativeBank,
                        "predicted bank rises above actual native terrain at " + bx + "," + z);
                banks++;
            }
        }
        require(riverSamples >= 100 && elevated >= 50 && banks >= 30, "river/bank fixture coverage too small");

        int high = 0, highest = Integer.MIN_VALUE;
        // The unchanged seed-12345 guide's range landmark, plus a 1536-block neighborhood.
        for (int x = -22689 - 768; x <= -22689 + 768; x += 64) {
            for (int z = 13142 - 768; z <= 13142 + 768; z += 64) {
                int actual = gen.top(x, z);
                if (guide.slide(x, z) <= 0) continue;
                int ceiling = bridge.ceiling(x, z, 154);
                require(ceiling >= actual, "raised mountain is above the production scan ceiling at " + x + "," + z);
                require(bridge.refine(x, z), "raised mountain bypassed mandatory refinement");
                highest = Math.max(highest, actual);
                if (actual > 255) {
                    high++;
                    if (columns.size() < 48) columns.add(nativeColumn(gen, guide, x, z, actual + 1));
                }
            }
        }
        require(high >= 5, "mountain fixture did not exercise terrain above vanilla y255");

        AmmoVanillaHeightColumn detached = new AmmoVanillaHeightColumn(gen.bs(), gen.gen().generatorSettings(), noises,
                seed, ContinentBench.H, snapshot);
        // A detached worker must use its captured inputs even if the raw global getters are cleared.
        ZoneTerrain.set(null);
        ContinentTerrain.set(null);
        AtomicReference<Throwable> failed = new AtomicReference<>();
        AtomicReference<RoadTerrain> road = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                RoadTerrain planner = road(gen, noises, snapshot);
                road.set(planner);
                for (int[] p : columns) {
                    int actual = detached.sample(p[0], p[1]);
                    require(actual == p[2], "detached production column mismatch at " + p[0] + "," + p[1]
                            + ": worker=" + actual + " native=" + p[2]);
                    require(TerrainWorldSnapshot.bound() == null, "worker leaked its scope after a column");
                    int[] both = planner.column(p[0], p[1]);
                    require(both[0] == p[2], "road combined column changed actual solid floor");
                    require(both[1] == p[3], "road combined column lost predicted river water/native mountain surface");
                    require(planner.floor(p[0], p[1]) == both[0] && planner.surface(p[0], p[1]) == both[1],
                            "road single/combined column paths disagree");
                    require(TerrainWorldSnapshot.bound() == null, "road worker leaked its terrain scope");
                }
            } catch (Throwable e) { failed.set(e); }
        }, "radaraddon-base-height-independent-review");
        worker.start(); worker.join();
        if (failed.get() != null) throw new AssertionError("actual projectile column failed", failed.get());
        ZoneTerrain.set(table); ContinentTerrain.set(guide);

        long fingerprint = bridge.fingerprint();
        ContinentGuide reread = read(guidePath);
        require(reread.id != guide.id, "restart fixture did not create a new guide instance");
        Object nextOwner = new Object();
        TerrainWorldSnapshot.begin(nextOwner, seed);
        TerrainWorldSnapshot.publish(nextOwner, seed, table, reread, xs, zs);
        TerrainWorldSnapshot restarted = TerrainWorldSnapshot.capture(nextOwner, seed);
        DhGroundContinent restartedBridge = new DhGroundContinent(restarted, true, gen.rs().router().finalDensity());
        require(restartedBridge.fingerprint() == fingerprint, "persistent fingerprint contains transient guide/server identity");
        require(!snapshot.isCurrent() && restarted.isCurrent(), "world change did not expire the previous epoch");
        AtomicReference<Integer> expired = new AtomicReference<>();
        Thread old = new Thread(() -> expired.set(detached.sample(columns.get(0)[0], columns.get(0)[1])),
                "radaraddon-base-height-expired-review");
        old.start(); old.join();
        require(expired.get() == Integer.MIN_VALUE, "old detached worker published terrain after a world change");
        boolean rejected = false;
        try { road.get().column(columns.get(0)[0], columns.get(0)[1]); }
        catch (IllegalStateException expected) { rejected = expected.getMessage().contains("world"); }
        require(rejected, "old road noise did not reject its obsolete world before sampling");
        TerrainWorldSnapshot.end(owner);
        require(restarted.isCurrent(), "stopping old world invalidated new world");
        Object disabledOwner = new Object();
        TerrainWorldSnapshot.begin(disabledOwner, seed);
        TerrainWorldSnapshot.publish(disabledOwner, seed, null, null);
        var disabled = TerrainWorldSnapshot.capture(disabledOwner, seed);
        require(new DhGroundContinent(disabled, true, gen.rs().router().finalDensity()).fingerprint() != fingerprint,
                "terrain off and continent on share a prediction fingerprint");
        TerrainWorldSnapshot.end(disabledOwner);
        System.out.println("REAL_PRODUCTION_RESULT checks=" + checks + " failed=0; river_columns=" + riverSamples
                + " elevated=" + elevated + " banks=" + banks + " mountains_above_255=" + high
                + " highest=" + highest + " detached_columns=" + columns.size());
        if (columns.size() > 24) System.out.println("HIGH_MOUNTAIN_POINT x=" + columns.get(24)[0] + " z="
                + columns.get(24)[1] + " ground=" + (columns.get(24)[2] - 1));
    }
}
