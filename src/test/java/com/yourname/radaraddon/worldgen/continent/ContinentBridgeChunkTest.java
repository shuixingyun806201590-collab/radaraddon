package com.yourname.radaraddon.worldgen.continent;

import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import org.junit.BeforeClass;
import org.junit.Test;

import static com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan.*;
import static org.junit.Assert.*;

/** Registry resolution and CARVERS writes on real protochunks, including non-axis-aligned spans. */
public class ContinentBridgeChunkTest {
    private static MappedRegistry<Biome> biomes;

    @BeforeClass public static void prepare() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (var material : BridgeMaterial.values()) ContinentBridgeKit.state(material).initCache();
        biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable(), false);
        biomes.register(Biomes.PLAINS, new Biome.BiomeBuilder().temperature(.8f).downfall(.4f)
                .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0)
                        .skyColor(0).build()).build(), Lifecycle.stable());
    }

    @Test public void roadAndRaisedRailShareAColumnWithoutSealingTheUnderpass() {
        Blocks.STONE.defaultBlockState().initCache();
        var road = new TrunkSegment(-48, 8, 48, 8, 71, 71, 0, false, null);
        var rail = new TrunkSegment(0, -48, 0, 48, 83, 83, 0, true, null);
        var guide = TrunkNetworkTest.flat(new ContinentTrunkNet(java.util.List.of(road, rail)));
        for (int cx = -1; cx <= 0; cx++) {
            var c = chunk(cx, 0);
            var point = new BlockPos.MutableBlockPos();
            for (int x = cx * 16; x < cx * 16 + 16; x++)
                for (int z = 0; z < 16; z++)
                    c.setBlockState(point.set(x, 73, z), Blocks.STONE.defaultBlockState(), false);
            assertEquals(73,c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG,0,8));
            assertTrue(TrunkSurface.place(c, guide));
            for (int x = cx * 16; x < cx * 16 + 16; x++) {
                assertEquals((48+x)%12<5 ? Blocks.WHITE_CONCRETE : Blocks.DEEPSLATE_TILES,
                        c.getBlockState(point.set(x, 71, 8)).getBlock());
                for (int y = 72; y <= 80; y++) assertTrue(c.getBlockState(point.set(x, y, 8)).isAir());
                if (Math.abs(x) <= 2) assertTrue(c.getBlockState(point.set(x,83,8)).is(Blocks.GRAVEL));
            }
        }
    }

    @Test public void highApproachKeepsTheValleyOpenAndSupportsTheDeck() {
        Blocks.STONE.defaultBlockState().initCache();
        var s=new TrunkSegment(0,8,64,8,125,131,0,false,null);
        var g=TrunkNetworkTest.flat(new ContinentTrunkNet(java.util.List.of(s)));
        var c=chunk(1,0);
        var p=new BlockPos.MutableBlockPos();
        for(int x=16;x<32;x++) for(int z=0;z<16;z++)
            c.setBlockState(p.set(x,65,z),Blocks.STONE.defaultBlockState(),false);
        assertTrue(TrunkSurface.place(c,g));
        for(int x=16;x<32;x++) {
            int deck=s.height(x,8);
            assertEquals(deck,ContinentShaping.trunkTop(g,x,8,65),0);
            assertFalse(c.getBlockState(p.set(x,deck,8)).isAir());
            assertFalse(c.getBlockState(p.set(x,deck-2,8)).isAir());
            assertEquals(Math.abs(x-28)>1,c.getBlockState(p.set(x,80,8)).isAir());
            assertTrue(c.getBlockState(p.set(x,80,15)).isAir());
        }
    }

    private static ProtoChunk chunk(int cx,int cz) {
        var result = new ProtoChunk(new ChunkPos(cx,cz), UpgradeData.EMPTY,
                LevelHeightAccessor.create(-64,384),biomes,null);
        result.setStatus(ChunkStatus.CARVERS);
        return result;
    }

    @Test public void inactiveNeighbourNeverAliasesIntoOwnSection() {
        var c = chunk(-1,0);
        var span = new TrunkBridgeSpan(-32,4,128,4,128,80,H2);
        ContinentBridgeKit.place(c,span,0,4,32,0,48);
        assertTrue(c.getBlockState(new BlockPos(-16,128,4)).isAir());
        ContinentBridgeKit.place(c,span,-16,4,16,0,48);
        assertTrue(c.getBlockState(new BlockPos(-16,128,4)).is(Blocks.WHITE_CONCRETE));
    }

    @Test public void diagonalDeckAcrossNegativeAndPositiveChunkEdges() {
        for(int kind=H1;kind<=R3;kind++) {
            int dx=kind==H2 ? 96 : 64;
            var s = new TrunkBridgeSpan(-32,-32,dx-32,dx-32,128,80,kind);
            int cells=0;
            for(int cx=-2;cx<=(dx-32)>>4;cx++) for(int cz=cx-1;cz<=cx+1;cz++) {
                var part=chunk(cx,cz);
                for(int x=cx*16;x<cx*16+16;x++) for(int z=cz*16;z<cz*16+16;z++) {
                    int along=(int)Math.round((x+z+64)*Math.sqrt(.5));
                    int lat=(int)Math.round((z-x)*Math.sqrt(.5));
                    if(along<0||along>s.length()||Math.abs(lat)>s.halfWidth())continue;
                    ContinentBridgeKit.place(part,s,x,z,along,lat,48);
                    if(Math.abs(lat)>s.deckHalfWidth())continue;
                    var block=part.getBlockState(new BlockPos(x,128,z));
                    assertFalse(block.isAir());
                    assertFalse(block.is(Blocks.BRICKS));
                    if(lat==0)cells++;
                    if(Math.abs(lat)<s.deckHalfWidth())for(int y=129;y<=134;y++)
                        assertTrue(part.getBlockState(new BlockPos(x,y,z)).isAir());
                }
            }
            assertEquals(dx+1,cells);
        }
    }
}
