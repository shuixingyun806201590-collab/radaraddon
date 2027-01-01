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

    @Test public void deepCutsKeepTheRidgeAndClearOnlyTheTravelEnvelope() {
        Blocks.STONE.defaultBlockState().initCache();
        for(boolean rail:new boolean[]{false,true}) {
            var s=new TrunkSegment(-32,8,64,8,71,71,0,rail,null);
            var guide=TrunkNetworkTest.flat(new ContinentTrunkNet(java.util.List.of(s)));
            var c=chunk(0,0);
            var p=new BlockPos.MutableBlockPos();
            for(int x=0;x<16;x++) for(int z=0;z<16;z++) for(int y=69;y<=99;y++)
                c.setBlockState(p.set(x,y,z),Blocks.STONE.defaultBlockState(),false);
            assertTrue(TrunkSurface.place(c,guide));
            int ceiling=rail?79:77;
            for(int x=0;x<16;x++) for(int z=0;z<16;z++) {
                assertTrue(c.getBlockState(p.set(x,99,z)).is(Blocks.STONE));
                assertTrue(c.getBlockState(p.set(x,ceiling+1,z)).is(Blocks.STONE));
                for(int y=72;y<=ceiling;y++)
                    assertEquals(Math.abs(z-8)<=s.half(),c.getBlockState(p.set(x,y,z)).isAir());
            }
        }
    }

    @Test public void approachTouchesBridgeAndHasOpenBearingsAcrossChunkBoundary() {
        Blocks.STONE.defaultBlockState().initCache();
        for(int kind:new int[]{H1,H2,R1,R2}) {
            var span=new TrunkBridgeSpan(0,8,192,8,128,70,kind);
            var approach=new TrunkSegment(-64,8,0,8,122,128,0,span.rail(),null);
            var bridge=new TrunkSegment(0,8,192,8,128,128,64,span.rail(),span);
            var guide=TrunkNetworkTest.flat(new ContinentTrunkNet(java.util.List.of(approach,bridge)));
            var p=new BlockPos.MutableBlockPos();
            int supports=0,gaps=0;
            for(int cx=-1;cx<=0;cx++) {
                var c=chunk(cx,0);
                for(int x=cx*16;x<cx*16+16;x++) for(int z=0;z<16;z++)
                    c.setBlockState(p.set(x,65,z),Blocks.STONE.defaultBlockState(),false);
                assertTrue(TrunkSurface.place(c,guide));
                for(int x=cx*16;x<cx*16+16;x++) {
                    int h=x<0?approach.height(x,8):span.deckY();
                    assertFalse(c.getBlockState(p.set(x,h,8)).isAir());
                    if(x<0)continue;
                    if(span.rail()) assertEquals(ContinentBridgeKit.state(BridgeMaterial.CAP),c.getBlockState(p.set(x,h,8)));
                    if(x!=0)continue;
                    for(int z=8-span.deckHalfWidth();z<=8+span.deckHalfWidth();z++) {
                        if(c.getBlockState(p.set(x,79,z)).isAir())gaps++;
                        else supports++;
                    }
                }
            }
            assertTrue("missing bearing type "+kind,supports>=2);
            assertTrue("sealed wall type "+kind,gaps>=2);
        }
    }

    @Test public void obliqueTowerLightsHaveOneRedTopPerLegAtFortyMetres() {
        assertTowerLights(new TrunkBridgeSpan(-96,-54,96,53,128,85,H2));
        assertTowerLights(new TrunkBridgeSpan(13316,14811,13536,14825,140,91,H2));
    }

    private static void assertTowerLights(TrunkBridgeSpan b) {
        Blocks.STONE.defaultBlockState().initCache();
        var s=new TrunkSegment(b.x0(),b.z0(),b.x1(),b.z1(),b.deckY(),b.deckY(),0,false,b);
        var guide=TrunkNetworkTest.flat(new ContinentTrunkNet(java.util.List.of(s)));
        var p=new BlockPos.MutableBlockPos();
        int dx=b.x1()-b.x0(),dz=b.z1()-b.z0();
        double length=Math.hypot(dx,dz);
        assertEquals(40,TOWER_HEIGHT);
        for(int t=0;t<2;t++) {
            int along=b.pierAlong(t);
            int u=b.x0()+(int)Math.round(dx*along/length),v=b.z0()+(int)Math.round(dz*along/length);
            int lamps=0;
            for(int cx=(u-5)>>4;cx<=(u+5)>>4;cx++) for(int cz=(v-5)>>4;cz<=(v+5)>>4;cz++) {
                var c=chunk(cx,cz);
                for(int x=cx*16;x<cx*16+16;x++) for(int z=cz*16;z<cz*16+16;z++)
                    c.setBlockState(p.set(x,46,z),Blocks.STONE.defaultBlockState(),false);
                TrunkSurface.place(c,guide);
                for(int x=cx*16;x<cx*16+16;x++) for(int z=cz*16;z<cz*16+16;z++) {
                    if(!c.getBlockState(p.set(x,b.topY(),z)).equals(ContinentBridgeKit.state(BridgeMaterial.RED)))continue;
                    lamps++;
                    assertEquals(ContinentBridgeKit.state(BridgeMaterial.GLASS),c.getBlockState(p.set(x,b.topY()-1,z)));
                    assertFalse(c.getBlockState(p.set(x,b.topY()-2,z)).isAir());
                    assertTrue(c.getBlockState(p.set(x,b.topY()+1,z)).isAir());
                }
            }
            assertEquals(2,lamps);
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
        var span = new TrunkBridgeSpan(-32,4,160,4,128,80,H2);
        ContinentBridgeKit.place(c,span,0,4,32,0,48);
        assertTrue(c.getBlockState(new BlockPos(-16,128,4)).isAir());
        ContinentBridgeKit.place(c,span,-16,4,16,0,48);
        var surface=c.getBlockState(new BlockPos(-16,128,4));
        assertTrue(surface.is(Blocks.WHITE_CONCRETE)||surface.is(Blocks.DEEPSLATE_TILES));
    }

    @Test public void diagonalDeckAcrossNegativeAndPositiveChunkEdges() {
        for(int kind=H1;kind<=R3;kind++) {
            int dx=kind==H2 ? 144 : 64;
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
                    assertFalse("hole in type "+kind+" at "+along+", "+lat,block.isAir());
                    assertFalse(block.is(Blocks.BRICKS));
                    if(lat==0)cells++;
                    if((kind==R1||kind==R2)&&lat==0)assertEquals(ContinentBridgeKit.state(BridgeMaterial.CAP),block);
                    boolean light=kind==H2 && lat==0 && along>0 && along<s.length() && along%18==0;
                    if(Math.abs(lat)<s.deckHalfWidth() && !light)for(int y=129;y<=134;y++)
                        assertTrue(part.getBlockState(new BlockPos(x,y,z)).isAir());
                }
            }
            assertEquals(dx+1,cells);
        }
    }
}
