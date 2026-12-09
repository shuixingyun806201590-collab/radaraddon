import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.dhground.*;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Entire production Maker tiles plus actual Minecraft/Netty packet encoding. No copied height or water algorithms. */
public final class FarMeshMakerReview {
    private static int checks, channelColumns, elevatedWater, highestActual, highestMesh;
    private static final List<Integer> errors = new ArrayList<>();
    private static void require(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    private static DhGroundMaker maker(ContinentBench.Gen g, Registry<Biome> biomes, TerrainWorldSnapshot snapshot, int mode) throws Exception {
        Constructor<DhGroundMaker> c = DhGroundMaker.class.getDeclaredConstructor(NoiseBasedChunkGenerator.class,
                RandomState.class, Registry.class, LevelHeightAccessor.class, boolean.class, TerrainWorldSnapshot.class, int.class);
        c.setAccessible(true);
        return c.newInstance(g.gen(), g.rs(), biomes, ContinentBench.H, true, snapshot, mode);
    }

    private static Registry<Biome> biomes() {
        MappedRegistry<Biome> registry = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable(), false);
        ContinentBench.VANILLA.lookupOrThrow(Registries.BIOME).listElements().forEach(h -> registry.register(h.key(), h.value(), Lifecycle.stable()));
        return registry.freeze();
    }

    private static void checkTile(DhGroundTile tile, ContinentBench.Gen nativeGen, ContinentGuide guide) {
        require(tile.corners != null && tile.colours != null, "production make omitted mesh samples/colours");
        require(tile.colours.length == 1024 && tile.palette.length > 0, "invalid colour payload");
        for (byte code : tile.colours) require(DhGroundColours.palette(code) < tile.palette.length, "colour palette index out of range");
        int size = tile.size(), cell = tile.cell();
        DhGroundContinent bridge = new DhGroundContinent(TerrainWorldSnapshot.bound(), true, nativeGen.rs().router().finalDensity());
        for (int i = -1; i <= DhGroundTile.N + 1; i++) for (int j = -1; j <= DhGroundTile.N + 1; j++) {
            int x = tile.tx * size + i * cell, z = tile.tz * size + j * cell;
            checkColumn(tile.corner(i, j), DhGroundWater.cornerTop(tile, i, j), x, z, nativeGen, bridge);
        }
        for (int i = -1; i <= DhGroundTile.N; i++) for (int j = -1; j <= DhGroundTile.N; j++) {
            int x = DhGroundTile.middle(tile.tier, tile.tx, i), z = DhGroundTile.middle(tile.tier, tile.tz, j);
            checkColumn(tile.height(i, j), DhGroundWater.middleTop(tile, i, j), x, z, nativeGen, bridge);
        }
    }

    private static void checkColumn(int mesh, int water, int x, int z, ContinentBench.Gen nativeGen, DhGroundContinent bridge) {
        int actual = nativeGen.top(x, z);
        require(mesh >= -56 && mesh < 320, "nonfinite/out of bounds overworld mesh sample");
        highestActual = Math.max(highestActual, actual);
        highestMesh = Math.max(highestMesh, mesh);
        errors.add(Math.abs(mesh - actual));
        int channel = bridge.channelBed(x, z);
        if (channel != DhGroundTile.NONE) {
            channelColumns++;
            require(mesh == actual, "integrated Maker channel differs from native generator at " + x + "," + z + ": " + mesh + "/" + actual);
            require(water == bridge.riverWater(x, z), "tile lost the river feature water level");
            if (water > 63) elevatedWater++;
        } else {
            require(mesh >= bridge.bankTop(x, z, DhGroundTile.NONE), "integrated Maker omitted the bank solid bound");
        }
    }

    private static void same(DhGroundTile a, DhGroundTile b, String why) {
        require(Arrays.equals(a.heights, b.heights), why + " middles");
        require(Arrays.equals(a.corners, b.corners), why + " corners");
        require(Arrays.equals(a.cornerWater, b.cornerWater), why + " corner water");
        require(Arrays.equals(a.heightWater, b.heightWater), why + " centre water");
    }

    private static void packet(DhGroundTile... tiles) {
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DhGroundTilesPacket.encode(new DhGroundTilesPacket(789, tiles), wire);
            int size = wire.readableBytes();
            DhGroundTilesPacket back = DhGroundTilesPacket.decode(wire);
            require(back.world == 789 && back.tiles.length == tiles.length && wire.readableBytes() == 0, "packet frame mismatch/trailing bytes");
            for (int k = 0; k < tiles.length; k++) {
                same(tiles[k], back.tiles[k], "actual FriendlyByteBuf packet round trip");
                require(Arrays.equals(tiles[k].cornerFrom, back.tiles[k].cornerFrom), "packet lost corner provenance");
                require(Arrays.equals(tiles[k].heightFrom, back.tiles[k].heightFrom), "packet lost middle provenance");
                require(Arrays.equals(tiles[k].colours, back.tiles[k].colours), "packet lost colours");
                require((tiles[k].fine == null) == (back.tiles[k].fine == null), "packet lost fine data presence");
                if (tiles[k].fine != null) {
                    require(Arrays.equals(tiles[k].fine.split, back.tiles[k].fine.split), "packet fine flags");
                    require(Arrays.equals(tiles[k].fine.sub, back.tiles[k].fine.sub), "packet fine sub-heights");
                    require(Arrays.equals(tiles[k].fine.waterX, back.tiles[k].fine.waterX), "packet fine edge-X water");
                    require(Arrays.equals(tiles[k].fine.waterZ, back.tiles[k].fine.waterZ), "packet fine edge-Z water");
                }
            }
            System.out.println("PACKET tiles=" + tiles.length + " bytes=" + size + " format=11 real_Minecraft_FriendlyByteBuf=true");
        } finally { wire.release(); }
    }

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
        require(guide != null && guide.matches(seed, xs, zs), "guide/seed mismatch");
        ZoneDistanceTable table = ZoneDistanceTable.build(xs, zs, (x, z) -> CampaignSingleZone.signedDistance(xs, zs, x, z));
        Object owner = new Object(); // Keep the weak snapshot owner alive throughout the run.
        TerrainWorldSnapshot.begin(owner, seed);
        TerrainWorldSnapshot.publish(owner, seed, table, guide, xs, zs);
        TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(owner, seed);
        ZoneTerrain.set(table);
        ContinentTerrain.set(guide);
        ContinentBench.Gen nativeGen = ContinentBench.gen(seed, true);
        Registry<Biome> biomes = biomes();
        DhGroundMaker finalMaker = maker(nativeGen, biomes, snapshot, DhGroundMaker.HEIGHTS_FINAL);
        DhGroundMaker roughMaker = maker(nativeGen, biomes, snapshot, DhGroundMaker.HEIGHTS_ROUGH);
        DhGroundMaker coastMaker = maker(nativeGen, biomes, snapshot, DhGroundMaker.HEIGHTS_COAST);
        List<DhGroundTile> tiles = new ArrayList<>();
        // Representative native terrain: high river/drop, a plain river, the landmark range, open sea, and negative x/z outside.
        int[][] points = {{-19650,12105}, {-25598,7123}, {-23137,13654}, {0,0}, {-40000,-40000}};
        try (TerrainWorldScope scope = TerrainWorldSnapshot.bind(snapshot)) {
            for (int[] point : points) {
                int tx = Math.floorDiv(point[0],64), tz = Math.floorDiv(point[1],64);
                DhGroundTile tile = finalMaker.make(0, tx, tz, true);
                tiles.add(tile);
                checkTile(tile,nativeGen,guide);
                if (table.distance(point[0],point[1]) < -256) {
                    same(tile,roughMaker.make(0,tx,tz,true),"rough setting ignored required TERR final-density correction");
                    same(tile,coastMaker.make(0,tx,tz,true),"coast-only setting ignored required TERR final-density correction");
                }
                DhGroundTile east = finalMaker.make(0,tx+1,tz,true);
                for (int j=-1;j<=DhGroundTile.N+1;j++) {
                    require(tile.corner(DhGroundTile.N,j)==east.corner(0,j),"adjacent negative-coordinate corner seam");
                    require(DhGroundWater.cornerTop(tile,DhGroundTile.N,j)==DhGroundWater.cornerTop(east,0,j),"adjacent water seam");
                }
                System.out.println("TILE " + point[0] + "," + point[1] + " localWater=" + DhGroundWater.local(tile)
                        + " fine=" + (tile.fine != null ? tile.fine.splitCells() : 0));
            }
        }
        require(channelColumns > 0 && elevatedWater > 0, "fixtures did not exercise elevated channels");
        require(highestActual > 255 && highestMesh > 255, "raised landmark was truncated at vanilla top_slide");
        require(DhGroundMaker.COLUMNS_CHECKED.get() > 0 && DhGroundMaker.COLUMNS_DIFFERENT.get() == 0,
                "production cached/plain terrain differs: " + DhGroundMaker.COLUMNS_DIFFERENT.get());

        ContinentBench.Gen vanilla = ContinentBench.gen(seed,false);
        DhGroundMaker vanillaMaker = maker(vanilla,biomes(),snapshot,DhGroundMaker.HEIGHTS_FINAL);
        DhGroundTile outside = tiles.get(tiles.size()-1);
        same(outside,vanillaMaker.make(0,outside.tx,outside.tz,true),"outside-region vanilla equivalence");
        DhGroundTile river = tiles.get(0);
        int x = river.tx*river.size(), z = river.tz*river.size();
        var dry = new DhGroundTruthApply.Column(x,z,40,DhGroundSurfaceRule.NO_WATER,DhGroundTruthApply.L0);
        var dryMiddle = new DhGroundTruthApply.Column(x+4,z+4,40,DhGroundSurfaceRule.NO_WATER,DhGroundTruthApply.L0);
        DhGroundTile corrected = DhGroundTruthApply.apply(List.of(dry,dryMiddle), k -> k==river.key()?river:null,0).get(river.key());
        require(corrected != null && corrected.fine == null,"true old terrain left predicted fine geometry");
        packet(river,tiles.get(1),tiles.get(2),tiles.get(3),outside,corrected);
        DhGroundTile retained = DhGroundTruthApply.retain(river,corrected);
        require(retained.corner(0,0)==40 && DhGroundWater.cornerTop(retained,0,0)==DhGroundTile.NO_WATER,"repeat prediction displaced true dry corner");
        DhGroundTile newer = DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(x,z,42,44,DhGroundTruthApply.L0)),
                k -> k==corrected.key()?corrected:null,0).get(corrected.key());
        require(DhGroundTruthApply.retain(newer,corrected)==newer && newer.corner(0,0)==42,"equal-source fresh incoming observation lost");

        Object next = new Object();
        TerrainWorldSnapshot.begin(next,seed);
        TerrainWorldSnapshot.publish(next,seed,null,null);
        boolean cancelled=false;
        try { finalMaker.make(0,0,0,true); } catch (java.util.concurrent.CancellationException expected) {cancelled=true;}
        require(cancelled,"obsolete maker published another world's tile");
        require(owner != next,"owner anchors");
        Collections.sort(errors);
        System.out.println("MAKER PASS checks="+checks+" channel_columns="+channelColumns+" elevated_water="+elevatedWater
                +" native_max="+highestActual+" mesh_max="+highestMesh+" existing_LOD_abs_error_p95="+errors.get(errors.size()*95/100)
                +" existing_LOD_abs_error_max="+errors.get(errors.size()-1)+" cached_plain_checked="+DhGroundMaker.COLUMNS_CHECKED.get());
        System.out.println("LIMITS: genuine Minecraft generator and full production Maker; config/server-budget/Forge tags/dispatch are fixtures; no Forge feature placement or GPU replay; source-target17 does not verify Java17 platform API.");
    }
}
