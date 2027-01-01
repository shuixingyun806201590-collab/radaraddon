package com.yourname.radaraddon.worldgen.continent;

import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.campaign.CampaignRoadStyle;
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
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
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
        for (var block : new net.minecraft.world.level.block.Block[]{Blocks.DIRT_PATH,Blocks.COARSE_DIRT,
                Blocks.ROOTED_DIRT,Blocks.GRASS_BLOCK}) block.defaultBlockState().initCache();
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
            assertEquals(73,c.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,0,8));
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
            assertEquals(65,ContinentShaping.trunkTop(g,x,8,65),0);
            assertEquals(deck,g.trunks().surfaceY(x,8));
            assertFalse(c.getBlockState(p.set(x,deck,8)).isAir());
            assertFalse(c.getBlockState(p.set(x,deck-2,8)).isAir());
            assertEquals(Math.abs(x-28)>1,c.getBlockState(p.set(x,80,8)).isAir());
            assertTrue(c.getBlockState(p.set(x,80,15)).isAir());
        }
    }

    @Test public void wetLowlandPavementRestsOnSolidFillWithNoPiersOrLampPosts() {
        Blocks.STONE.defaultBlockState().initCache();
        Blocks.WATER.defaultBlockState().initCache();
        for(int tier:new int[]{TrunkSegment.HIGHWAY,TrunkSegment.NATIONAL,TrunkSegment.RURAL,TrunkSegment.RAIL}) {
            boolean rail=tier==TrunkSegment.RAIL;
            var s=new TrunkSegment(-28,8,36,8,71,71,0,rail,null,tier);
            var g=TrunkNetworkTest.flat(new ContinentTrunkNet(java.util.List.of(s)));
            var c=chunk(0,0);
            var p=new BlockPos.MutableBlockPos();
            for(int x=0;x<16;x++)for(int z=0;z<16;z++)for(int y=62;y<=66;y++)
                c.setBlockState(p.set(x,y,z),(y<=63?Blocks.STONE:Blocks.WATER).defaultBlockState(),false);
            Heightmap.primeHeightmaps(c,java.util.EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG));
            assertTrue(TrunkSurface.place(c,g));
            int half=switch(tier) {
                case TrunkSegment.HIGHWAY -> 7;
                case TrunkSegment.NATIONAL -> 5;
                case TrunkSegment.RURAL -> 4;
                default -> 4;
            };
            for(int x=0;x<16;x++) for(int side=-half;side<=half;side++) {
                int z=8+side;
                for(int y=63;y<71;y++) {
                    var fill=c.getBlockState(p.set(x,y,z));
                    assertFalse(fill.isAir() || !fill.getFluidState().isEmpty() || fill.is(Blocks.LIGHT_GRAY_CONCRETE));
                }
                var surface=tier==TrunkSegment.RURAL ?
                        CampaignRoadStyle.rural(CampaignRoadStyle.DIRT,x,71,z,Math.abs(side),false).getBlock() :
                        Math.abs(side)==half ? Blocks.POLISHED_ANDESITE : rail ? Blocks.GRAVEL :
                        side==0 && (x+28)%12<5 ? Blocks.WHITE_CONCRETE : Blocks.DEEPSLATE_TILES;
                assertTrue(c.getBlockState(p.set(x,71,z)).is(surface));
                for(int y=72;y<=77;y++)assertTrue(c.getBlockState(p.set(x,y,z)).isAir());
            }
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
            for(int x=0;x<16;x++) for(int z=0;z<16;z++) {
                assertTrue(c.getBlockState(p.set(x,99,z)).is(Blocks.STONE));
                int side=Math.abs(z-8);
                int clearance=side>s.half()?0:com.yourname.radaraddon.campaign.road.RoadSection.bore(side,s.half(),rail);
                for(int y=72;y<=71+clearance;y++) assertTrue(c.getBlockState(p.set(x,y,z)).isAir());
                assertFalse(c.getBlockState(p.set(x,72+clearance,z)).isAir());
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

    private static int seabed(int x,int z) {
        return 50+Math.floorMod(x+3*z,6);
    }

    /** Real CARVERS chunks with an uneven submerged stone bed, including negative chunk indices. */
    private static Map<Long,ProtoChunk> generate(TrunkBridgeSpan b) {
        Blocks.STONE.defaultBlockState().initCache();
        Blocks.WATER.defaultBlockState().initCache();
        var segment=new TrunkSegment(b.x0(),b.z0(),b.x1(),b.z1(),b.deckY(),b.deckY(),0,b.rail(),b);
        var guide=TrunkNetworkTest.flat(new ContinentTrunkNet(java.util.List.of(segment)));
        var chunks=new HashMap<Long,ProtoChunk>();
        var p=new BlockPos.MutableBlockPos();
        int r=b.halfWidth();
        for(int cx=(Math.min(b.x0(),b.x1())-r)>>4;cx<=(Math.max(b.x0(),b.x1())+r)>>4;cx++)
            for(int cz=(Math.min(b.z0(),b.z1())-r)>>4;cz<=(Math.max(b.z0(),b.z1())+r)>>4;cz++) {
                if(segment.distance2(cx*16+7.5,cz*16+7.5)>(r+12)*(r+12)) continue;
                var c=chunk(cx,cz);
                for(int x=cx*16;x<cx*16+16;x++) for(int z=cz*16;z<cz*16+16;z++) {
                    int bed=seabed(x,z);
                    for(int y=bed-4;y<=63;y++)
                        c.setBlockState(p.set(x,y,z),(y<=bed?Blocks.STONE:Blocks.WATER).defaultBlockState(),false);
                }
                Heightmap.primeHeightmaps(c,
                        java.util.EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG));
                for(int x=cx*16;x<cx*16+16;x++) for(int z=cz*16;z<cz*16+16;z++)
                    assertEquals(seabed(x,z),c.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,x&15,z&15));
                TrunkSurface.place(c,guide);
                chunks.put(ChunkPos.asLong(cx,cz),c);
            }
        return chunks;
    }

    private static BlockPos project(TrunkBridgeSpan b,int along,int side,int rise) {
        double dx=b.x1()-b.x0(),dz=b.z1()-b.z0(),length=Math.hypot(dx,dz);
        return new BlockPos(b.x0()+(int)Math.round((dx*along-dz*side)/length),b.deckY()+rise,
                b.z0()+(int)Math.round((dz*along+dx*side)/length));
    }

    private static BlockState state(Map<Long,ProtoChunk> chunks,BlockPos p) {
        return chunks.get(ChunkPos.asLong(p.getX()>>4,p.getZ()>>4)).getBlockState(p);
    }

    private static void solid(Map<Long,ProtoChunk> chunks,BlockPos p) {
        var c=chunks.get(ChunkPos.asLong(p.getX()>>4,p.getZ()>>4));
        assertTrue("missing load-bearing block at "+p,c.getBlockState(p).isCollisionShapeFullBlock(c,p));
    }

    @Test public void concreteLegsAreThreeByThreeAndBothCrossBeamsAreTwoBlocksDeep() {
        var b=new TrunkBridgeSpan(-48,0,144,0,128,80,H2);
        var parts=generate(b);
        for(int tower=0;tower<2;tower++) {
            int p=b.pierAlong(tower);
            for(int a=p-1;a<=p+1;a++) for(int side:new int[]{-1,1}) {
                for(int lat=9;lat<=11;lat++) for(int h=0;h<=7;h++) solid(parts,project(b,a,lat*side,h));
                for(int h=8;h<39;h++) for(int lat=towerSide(h);lat<=towerSide(h)+2;lat++)
                    solid(parts,project(b,a,lat*side,h));
            }
            for(int h:new int[]{26,27,37,38}) for(int lat=-towerSide(h);lat<=towerSide(h);lat++)
                solid(parts,project(b,p,lat,h));
            for(int h:new int[]{25,28,36,39})assertTrue(state(parts,project(b,p,0,h)).isAir());
        }
    }

    @Test public void tiltedTowerAndDeckAnchorsAreSolidWithoutPhysicalGlassStays() {
        // Includes the oblique tower used in the visual regression and spans across negative chunks.
        for(var b:new TrunkBridgeSpan[]{new TrunkBridgeSpan(7078,8681,7193,8819,178,89,H2),
                new TrunkBridgeSpan(-96,-54,96,53,128,85,H2)}) {
            var parts=generate(b);
            var top=new HashSet<BlockPos>();
            var foot=new HashSet<BlockPos>();
            for(int t=0;t<2;t++) for(int side:new int[]{-1,1}) for(int i=0;i<7;i++) {
                int h=20+i*3,p=b.pierAlong(t);
                if(i==0) {
                    BlockPos base=project(b,p,side*10,0);
                    for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++) solid(parts,base.offset(x,0,z));
                }
                top.add(project(b,p,side*(towerSide(h)+1),h));
                for(int dir:new int[]{-1,1})foot.add(project(b,p+dir*(10+5*i),9*side,2));
            }
            assertEquals(28,top.size());
            assertEquals(56,foot.size());
            for(var anchors:java.util.List.of(top,foot)) for(var pos:anchors) {
                assertEquals("anchor "+pos,Blocks.POLISHED_ANDESITE,state(parts,pos).getBlock());
                solid(parts,pos);
            }
            for (var pos:foot) {
                var base=pos.below(2);
                assertTrue("detached socket "+base, java.util.stream.Stream.of(base.north(),base.south(),base.west(),base.east())
                        .anyMatch(p->!state(parts,p).isAir()));
            }
            var at=new BlockPos.MutableBlockPos();
            for(var c:parts.values()) {
                int bx=c.getPos().getMinBlockX(),bz=c.getPos().getMinBlockZ();
                for(int x=bx;x<bx+16;x++)for(int z=bz;z<bz+16;z++)for(int y=b.deckY()+1;y<=b.topY();y++) {
                    var block=c.getBlockState(at.set(x,y,z));
                    if(block.getBlock() instanceof StainedGlassPaneBlock || block.is(Blocks.GLASS_PANE))
                        fail("physical cable pane at "+at);
                }
            }
        }
    }

    @Test public void pierFootprintsPenetrateEachLocalBedAndKeepTheChannelOpen() {
        for(int kind:new int[]{H1,H2,R1,R2}) {
            int dx=kind==H2||kind==R2?154:62;
            var b=new TrunkBridgeSpan(-48,-32,dx-48,dx-32,128,79,kind);
            var parts=generate(b);
            assertTrue(b.pierCount()>=2);
            for(int j=0;j<b.pierCount();j++) {
                var mid=project(b,b.pierAlong(j),0,0);
                int bed=seabed(mid.getX(),mid.getZ());
                solid(parts,mid.atY(bed+1));
                assertTrue(state(parts,mid.atY(bed-3)).is(Blocks.DEEPSLATE_BRICKS)
                        ||state(parts,mid.atY(bed-3)).is(Blocks.POLISHED_DEEPSLATE));
            }
            // Check every wet footing cell, not just the central axis of each pier.
            var p=new BlockPos.MutableBlockPos();
            for(var c:parts.values()) {
                int bx=c.getPos().getMinBlockX(),bz=c.getPos().getMinBlockZ();
                for(int x=bx;x<bx+16;x++) for(int z=bz;z<bz+16;z++) {
                    int bed=seabed(x,z);
                    var toe=c.getBlockState(p.set(x,bed+1,z));
                    if(!toe.is(Blocks.DEEPSLATE_BRICKS)&&!toe.is(Blocks.POLISHED_DEEPSLATE)) continue;
                    for(int h=0;h<=3;h++) assertEquals("foundation "+x+","+z+" type="+kind,
                            toe,c.getBlockState(p.set(x,bed-h,z)));
                }
            }
            var free=project(b,(b.pierAlong(0)+b.pierAlong(1))/2,0,0);
            int bed=seabed(free.getX(),free.getZ());
            assertTrue(state(parts,free.atY(bed)).is(Blocks.STONE));
            assertTrue(state(parts,free.atY(bed+1)).is(Blocks.WATER));
        }
    }

    @Test public void aWaterSurfaceOrAirHintCannotLeavePierBasesAboveRock() {
        Blocks.STONE.defaultBlockState().initCache();
        Blocks.WATER.defaultBlockState().initCache();
        for(int kind:new int[]{H1,H2,R1,R2}) for(int hint:new int[]{63,70}) {
            var b=new TrunkBridgeSpan(0,0,192,0,128,88,kind);
            int x=b.pierAlong(0);
            var c=chunk(x>>4,0);
            var p=new BlockPos.MutableBlockPos();
            for(int y=35;y<=63;y++)
                c.setBlockState(p.set(x,y,0),(y<=40?Blocks.STONE:Blocks.WATER).defaultBlockState(),false);
            ContinentBridgeKit.place(c,b,x,0,x,0,hint);
            for(int y=37;y<=41;y++) {
                var toe=c.getBlockState(p.set(x,y,0));
                assertTrue("unanchored pier type "+kind+" with height hint "+hint,
                        toe.is(Blocks.DEEPSLATE_BRICKS)||toe.is(Blocks.POLISHED_DEEPSLATE));
            }
        }
    }

    @Test public void angledApproachAndWideFlyoverMarginCannotClipAPortal() {
        // At (0,3) the approach is 4.978 m away, the bridge 5.0 m. Only the bridge covers the cell.
        var b=new TrunkBridgeSpan(0,8,256,8,128,75,R2);
        var rail=new TrunkSegment(0,8,256,8,128,128,32,true,b,TrunkSegment.RAIL);
        var approach=new TrunkSegment(-32,5,0,8,125,128,0,true,null,TrunkSegment.RAIL);
        var highway=new TrunkSegment(-64,-7,64,-7,81,81,0,false,null,TrunkSegment.HIGHWAY);
        var net=new ContinentTrunkNet(java.util.List.of(highway,approach,rail));
        assertTrue(approach.distance2(0,3)<rail.distance2(0,3));
        assertFalse(ContinentTrunkNet.paved(approach,0,3));
        assertSame(rail,TrunkSurface.bridgeEnd(net,approach,0,3));
        assertTrue(ContinentTrunkNet.flyover(highway,rail,0,3));
        assertFalse(ContinentTrunkNet.paved(highway,0,3));
        var c=chunk(0,0);
        var p=new BlockPos.MutableBlockPos();
        Blocks.STONE.defaultBlockState().initCache();
        for(int x=0;x<16;x++) for(int z=0;z<16;z++) for(int y=40;y<=46;y++)
            c.setBlockState(p.set(x,y,z),Blocks.STONE.defaultBlockState(),false);
        assertTrue(TrunkSurface.place(c,TrunkNetworkTest.flat(net)));
        for(int z:new int[]{3,13}) for(int y=43;y<=135;y++) {
            assertFalse("portal gap "+z+"/"+y,c.getBlockState(p.set(0,y,z)).isAir());
            if(y>128) assertTrue(c.getBlockState(p).is(Blocks.POLISHED_DEEPSLATE));
        }
    }

    @Test public void aTrueUnderpassKeepsTheUpperTrussWithoutBlockingTheRoadBelow() {
        var b=new TrunkBridgeSpan(0,8,256,8,128,75,R2);
        var rail=new TrunkSegment(0,8,256,8,128,128,32,true,b,TrunkSegment.RAIL);
        var highway=new TrunkSegment(0,-64,0,64,81,81,0,false,null,TrunkSegment.HIGHWAY);
        var net=new ContinentTrunkNet(java.util.List.of(highway,rail));
        var c=chunk(0,0);
        var p=new BlockPos.MutableBlockPos();
        Blocks.STONE.defaultBlockState().initCache();
        for(int x=0;x<16;x++) for(int z=0;z<16;z++)
            c.setBlockState(p.set(x,81,z),Blocks.STONE.defaultBlockState(),false);
        assertTrue(TrunkSurface.place(c,TrunkNetworkTest.flat(net)));
        for(int z:new int[]{3,13}) {
            for(int y=82;y<=126;y++)assertTrue(c.getBlockState(p.set(0,y,z)).isAir());
            for(int y=128;y<=135;y++)assertTrue(c.getBlockState(p.set(0,y,z)).is(Blocks.POLISHED_DEEPSLATE));
        }
    }

    @Test public void railEndPostsCarryTheChordToTheBedOnBothBanks() {
        for(int kind:new int[]{R1,R2}) {
            var b=new TrunkBridgeSpan(-16,8,kind==R1?47:107,8,128,75,kind);
            var parts=generate(b);
            for(int a:new int[]{0,b.length()}) for(int side:new int[]{-1,1}) {
                var pos=project(b,a,side*5,0);
                for(int h=seabed(pos.getX(),pos.getZ())-3;h<=135;h++) solid(parts,pos.atY(h));
                for(int h=129;h<=135;h++)assertTrue(state(parts,pos.atY(h)).is(Blocks.POLISHED_DEEPSLATE));
                for(int lat=0;lat<=4;lat++) for(int h=1;h<=8;h++)
                    assertTrue(state(parts,project(b,a,side*lat,h)).isAir());
            }
        }
    }

    @Test public void obliqueRailChordsAndTwelveMetreWebsShareFacesAtEveryStep() {
        for(var b:new TrunkBridgeSpan[]{
                new TrunkBridgeSpan(-29,-29,29,29,128,75,R1),
                new TrunkBridgeSpan(-22,-39,11,31,128,75,R1),
                new TrunkBridgeSpan(-80,72,72,-80,128,75,R2),
                new TrunkBridgeSpan(-96,-54,96,53,128,75,R2)}) {
            var parts=generate(b);
            for(int side:new int[]{-1,1}) verifyTruss(b,parts,side);
        }
    }

    private static void verifyTruss(TrunkBridgeSpan b,Map<Long,ProtoChunk> parts,int side) {
        Set<BlockPos> top=new HashSet<>(),bottom=new HashSet<>();
        Map<BlockPos,Integer> actual=new HashMap<>();
        double dx=b.x1()-b.x0(),dz=b.z1()-b.z0(),length=Math.hypot(dx,dz);
        for(var c:parts.values()) {
            int bx=c.getPos().getMinBlockX(),bz=c.getPos().getMinBlockZ();
            for(int x=bx;x<bx+16;x++) for(int z=bz;z<bz+16;z++) {
                int a=(int)Math.round(((x-b.x0())*dx+(z-b.z0())*dz)/length);
                int lat=side*(int)Math.round(((z-b.z0())*dx-(x-b.x0())*dz)/length);
                if(a<0||a>b.length()||lat<b.deckHalfWidth()-1||lat>b.deckHalfWidth())continue;
                boolean post=a<2 || b.length()-a<2;
                int step=a%24;
                int diagonal=7-Math.round(7*Math.min(step,24-step)/12f);
                for(int h=0;h<=7;h++) {
                    var p=new BlockPos(x,b.deckY()+h,z);
                    var block=c.getBlockState(p);
                    boolean solid=!block.isAir();
                    if(solid)assertTrue(block.isCollisionShapeFullBlock(c,p));
                    if(h==0||h==7) {
                        assertTrue("broken chord "+p,solid);
                        (h==0?bottom:top).add(p);
                    } else if(post) {
                        assertTrue("missing end post "+p,solid);
                        int bed=seabed(x,z);
                        if(h==1) for(int y=bed-3;y<=b.deckY();y++) solid(parts,p.atY(y));
                    } else if(solid && Math.abs(h-diagonal)>1)fail("closed triangular opening at "+p);
                    if(solid)actual.put(p,a);
                }
            }
        }
        assertConnected(top);
        assertConnected(bottom);
        assertConnected(new HashSet<>(actual.keySet()));
        // A detached brace can hide in a connected truss. Validate each complete 12 m run separately.
        for(int a=0;a+12<=b.length();a+=12) {
            var web=new HashSet<BlockPos>();
            for(var e:actual.entrySet()) if(e.getValue()>=a && e.getValue()<=a+12) web.add(e.getKey());
            assertConnected(web);
        }
    }

    private static void assertConnected(Set<BlockPos> cells) {
        assertFalse(cells.isEmpty());
        var pending=new ArrayDeque<BlockPos>();
        pending.add(cells.iterator().next());
        cells.remove(pending.peek());
        while(!pending.isEmpty()) {
            var p=pending.remove();
            for(int dx=-1;dx<=1;dx++) for(int dy=-1;dy<=1;dy++) for(int dz=-1;dz<=1;dz++) {
                if(Math.abs(dx)+Math.abs(dy)+Math.abs(dz)!=1)continue;
                var n=p.offset(dx,dy,dz);
                if(cells.remove(n))pending.add(n);
            }
        }
        if(!cells.isEmpty())fail("disconnected truss member at "+cells.iterator().next());
    }

    static ProtoChunk chunk(int cx,int cz) {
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
                    int clearance=s.rail()?5:8;
                    if(Math.abs(lat)<clearance)for(int y=129;y<=(s.rail()?136:134);y++)
                        assertTrue(part.getBlockState(new BlockPos(x,y,z)).isAir());
                }
            }
            assertEquals(dx+1,cells);
        }
    }
}
