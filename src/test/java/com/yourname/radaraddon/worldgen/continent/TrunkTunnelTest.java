package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.road.RoadSection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.EnumSet;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;

import static com.yourname.radaraddon.worldgen.continent.TrunkSegment.*;
import static org.junit.Assert.*;

public class TrunkTunnelTest {
    @BeforeClass public static void boot() {
        ContinentBridgeChunkTest.prepare();
        for(var b:List.of(Blocks.STONE,Blocks.POLISHED_ANDESITE,Blocks.STONE_BRICKS,Blocks.SMOOTH_STONE,
                Blocks.POLISHED_DEEPSLATE,Blocks.DEEPSLATE_BRICKS,Blocks.SEA_LANTERN,Blocks.STONE_BRICK_SLAB,
                Blocks.CHISELED_STONE_BRICKS,Blocks.LIGHT_GRAY_CONCRETE)) b.defaultBlockState().initCache();
    }

    @Test public void obliqueLampStationsHaveOneFixtureEach() {
        for(int dz:new int[]{-63,17,42,63}) {
            var s=new TrunkSegment(0,0,63,dz,70,71,5,false,null,RURAL);
            double len=Math.hypot(63,dz);
            int count=0;
            for(int x=0;x<=63;x++) for(int z=-63;z<=63;z++) {
                int along=(int)Math.round(len*s.projection(x,z));
                if(TrunkTunnel.lamp(s,x,z,along)) {
                    assertTrue(s.ruralSide(x,z)<=1);
                    count++;
                }
            }
            assertEquals((Math.round(len)+11)/12,count);
        }
    }

    @Test public void coveredThresholdMatchesOpenCutAndReservedEnvelope() {
        for(int tier:new int[]{HIGHWAY,NATIONAL,RURAL,RAIL}) {
            var s=new TrunkSegment(-64,0,64,0,70,70,0,tier==RAIL,null,tier);
            var net=new ContinentTrunkNet(List.of(s));
            int top=tier==RAIL?86:91;
            assertFalse(ContinentTrunkNet.covered(s,0,0,top));
            assertTrue(ContinentTrunkNet.covered(s,0,0,top+1));
            assertEquals(70,net.bank(0,0,top),0);
            assertEquals(top+1,net.bank(0,0,top+1),0);
            assertEquals(top-1,net.bank(0,s.half()+(s.rural()?2:0)+2*(top-71),top),0);
            assertEquals(70+(tier==RAIL?15:18),net.clearance(0,s.half()+3,0));
        }
    }

    @Test public void bothPortalsAreLinedAcrossNegativeChunkEdgesDespiteReversedGenerationOrder() {
        for(int tier:new int[]{HIGHWAY,NATIONAL,RURAL,RAIL}) ridge(tier);
    }

    private static void ridge(int tier) {
        var s=new TrunkSegment(-48,0,80,0,70,70,0,tier==RAIL,null,tier);
        var guide=TrunkNetworkTest.flat(new ContinentTrunkNet(List.of(s)));
        int crown=tier==RAIL?12:15, limit=tier==RAIL?16:21;
        var p=new BlockPos.MutableBlockPos();
        ContinentGuideBuilder.Ground terrain=(x,z)->70+limit+(x>=-16 && x<=31 && Math.abs(z)<=s.half()+1?1:0);
        int lights=0,ribs=0,portals=0;
        for(int cx:new int[]{2,1,-2,-1,0}) for(int cz:new int[]{0,-1}) {
            ChunkAccess c=ContinentBridgeChunkTest.chunk(cx,cz);
            for(int x=cx*16;x<cx*16+16;x++) for(int z=cz*16;z<cz*16+16;z++) {
                for(int y=68;y<=terrain.top(x,z);y++) c.setBlockState(p.set(x,y,z),Blocks.STONE.defaultBlockState(),false);
            }
            assertTrue(TrunkSurface.place(c,guide,terrain));
            Heightmap.primeHeightmaps(c,EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG));
            assertTrue(TrunkSurface.place(c,guide,terrain)); // second CARVERS pass must preserve the same structure
            for(int x=cx*16;x<cx*16+16;x++) for(int z=cz*16;z<cz*16+16;z++) {
                int side=Math.abs(z),phase=Math.floorMod(x+48,12);
                if(x< -16 || x>31) {
                    if(side<=s.half()) for(int h=1;h<=limit;h++) assertTrue(c.getBlockState(p.set(x,70+h,z)).isAir());
                    continue;
                }
                boolean portal=x==-16 || x==31;
                int open=side<=s.half()?RoadSection.bore(side,s.half(),s.rail()):0;
                if(side<=s.half()) {
                    var road=c.getBlockState(p.set(x,70,z));
                    assertFalse(road.isAir());
                    if(side==s.half()) assertTrue(road.is(Blocks.POLISHED_ANDESITE));
                    if(side==0 && !s.rural() && !s.rail()) assertEquals(phase<5,road.is(Blocks.WHITE_CONCRETE));
                    if(side==0) assertEquals(crown,open);
                    if(!s.rail() && side<s.half()) assertTrue(open>=12);
                    for(int h=1;h<=open;h++) assertTrue(c.getBlockState(p.set(x,70+h,z)).isAir());
                    var roof=c.getBlockState(p.set(x,71+open,z));
                    assertFalse(roof.isAir() || roof.is(Blocks.STONE));
                    assertEquals(side==0 && phase==6,roof.is(Blocks.SEA_LANTERN));
                    if(roof.is(Blocks.SEA_LANTERN)) lights++;
                    if(!portal && side==0 && phase==0) {
                        assertTrue(roof.is(Blocks.DEEPSLATE_BRICKS));
                        ribs++;
                    }
                }
                if(side==s.half()+1) {
                    for(int h=1;h<=RoadSection.bore(s.half(),s.half(),s.rail())+1;h++) {
                        var wall=c.getBlockState(p.set(x,70+h,z));
                        assertFalse(wall.isAir() || wall.is(Blocks.STONE));
                        if(h==4) assertEquals(phase==6,wall.is(Blocks.SEA_LANTERN));
                        if(h<=3) assertTrue(wall.is(Blocks.POLISHED_DEEPSLATE));
                    }
                }
                if(portal && side<=s.footprint()) {
                    for(int h=open+1;h<=crown+3;h++) {
                        var face=c.getBlockState(p.set(x,70+h,z));
                        assertFalse(face.isAir() || face.is(Blocks.STONE));
                        if(h==crown+3) assertTrue(face.is(Blocks.STONE_BRICK_SLAB));
                    }
                    if(side==0) {
                        assertTrue(c.getBlockState(p.set(x,72+crown,z)).is(Blocks.CHISELED_STONE_BRICKS));
                        portals++;
                    }
                } else if(!portal && side<=s.half()+1) {
                    for(int h=limit-2;h<=limit+1;h++) assertTrue(c.getBlockState(p.set(x,70+h,z)).is(Blocks.STONE));
                }
            }
        }
        assertEquals(4,lights);
        assertEquals(4,ribs);
        assertEquals(2,portals);
    }

    @Test public void foreignColumnRejectedBeforeTerrainProbeOrAliasedWrite() {
        var s=new TrunkSegment(-48,0,48,0,70,70,0,false,null,HIGHWAY);
        var c=ContinentBridgeChunkTest.chunk(-1,0);
        var tunnels=new TrunkTunnel((x,z)->{throw new AssertionError("foreign column");});
        assertFalse(tunnels.column(c,new BlockPos.MutableBlockPos(),s,0,0,48,100));
        for(int y=69;y<90;y++) assertTrue(c.getBlockState(new BlockPos(-16,y,0)).isAir());
    }
}
