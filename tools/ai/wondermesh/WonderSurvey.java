import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.dhground.WonderTileChecks;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.Registries;

import java.io.*;
import java.nio.file.*;
import java.util.Comparator;

/** Run offline with tools/ai/terr2/ContinentBench.java and the mapped production classes.
 * Optional argument is a scratch cache for the benchmark's seed-12345 guide, never a player save. */
public final class WonderSurvey {
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        long seed = 12345L;
        var shape = CampaignSingleZone.shape(seed);
        double[] xs = shape.xs(), zs = shape.zs();
        var table = ZoneDistanceTable.build(xs, zs, (x,z) -> CampaignSingleZone.signedDistance(xs,zs,x,z));
        ZoneTerrain.set(table);
        var gen = ContinentBench.gen(seed, true);
        Path file = args.length == 0 ? null : Path.of(args[0]);
        ContinentGuide guide;
        if (file != null && Files.isRegularFile(file)) {
            try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
                guide = ContinentGuide.read(in);
            }
        } else {
            System.out.println("Sampling river elevations on the seeded noise router");
            guide = ContinentGuideBuilder.buildAll(seed, xs, zs, gen::top);
            if (file != null) try (var out = new DataOutputStream(new BufferedOutputStream(
                    Files.newOutputStream(file, StandardOpenOption.CREATE_NEW)))) { guide.write(out); }
        }
        if (guide == null || !guide.matches(seed, xs, zs) || guide.version != ContinentGuide.VERSION)
            throw new AssertionError("wrong guide");
        ContinentTerrain.set(guide);
        Object owner = new Object();
        TerrainWorldSnapshot.begin(owner, seed);
        TerrainWorldSnapshot.publish(owner, seed, table, guide, xs, zs);
        var snapshot = TerrainWorldSnapshot.capture(owner, seed);
        var biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable(), false);
        ContinentBench.VANILLA.lookupOrThrow(Registries.BIOME).listElements()
                .sorted(Comparator.comparing(h -> h.key().location().toString()))
                .forEach(h -> biomes.register(h.key(), h.value(), Lifecycle.stable()));
        WonderTileChecks.check(snapshot, gen.gen(), gen.rs(), biomes.freeze(), ContinentBench.H);
        for (boolean legacy : new boolean[]{false,true}) {
            var dry = (legacy ? ContinentGuideBuilder.buildLegacy(seed,xs,zs)
                    : ContinentGuideBuilder.build(seed,xs,zs)).guideWithoutRivers();
            TerrainWorldSnapshot.begin(owner,seed);
            TerrainWorldSnapshot.publish(owner,seed,table,dry,xs,zs);
            WonderTileChecks.dry(TerrainWorldSnapshot.capture(owner,seed),gen.rs());
        }
        System.out.println("PASS dry v9 and legacy v2");
        java.lang.ref.Reference.reachabilityFence(owner);
    }
}
