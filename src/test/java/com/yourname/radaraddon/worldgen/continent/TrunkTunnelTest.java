package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.CampaignRoadStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.chunk.ChunkAccess;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

public class TrunkTunnelTest {
    @BeforeClass public static void boot() {
        ContinentBridgeChunkTest.prepare();
        for(int i=0;i<9;i++) for(var b:CampaignRoadStyle.masonry(i)) b.defaultBlockState().initCache();
        Blocks.STONE.defaultBlockState().initCache();
        Blocks.SMOOTH_STONE.defaultBlockState().initCache();
        Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true).initCache();
    }

    @Test public void obliqueLampStationsHaveOneFixtureEach() {
        for(int dz:new int[]{-63,17,42,63}) {
            var s=new TrunkSegment(0,0,63,dz,70,71,5,false,null,TrunkSegment.RURAL);
            double len=Math.hypot(63,dz);
            int count=0;
            for(int x=0;x<=63;x++) for(int z=-63;z<=63;z++) {
                int along=(int)Math.round(len*s.projection(x,z));
                if(TrunkTunnel.lamp(s,x,z,along)) {
                    assertTrue(s.ruralSide(x,z)<=1);
                    count++;
                }
            }
            assertEquals((Math.round(len)+5)/12,count);
        }
    }

    @Test public void roofedDipStaysOpenAcrossChunkSeamsWithOnlyTwoPortals() { dip(false); }
    @Test public void shortOpenNotchDoesNotSplitTheBore() { dip(true); }

    private void dip(boolean openNotch) {
        var road=new TrunkSegment(-16,8,64,8,70,70,0,false,null,TrunkSegment.RURAL);
        var net=new ContinentTrunkNet(List.of(road));
        var guide=TrunkNetworkTest.flat(net);
        ChunkAccess[] chunks=new ChunkAccess[5];
        var p=new BlockPos.MutableBlockPos();
        for(int i=0;i<chunks.length;i++) {
            var c=chunks[i]=ContinentBridgeChunkTest.chunk(i-1,0);
            for(int x=(i-1)*16;x<i*16;x++) for(int z=0;z<16;z++) {
                int top=x<2 || x>45 || openNotch && x>=12 && x<21 ?70:!openNotch && x>=12 && x<36 ?81:90;
                for(int y=69;y<=top;y++) c.setBlockState(p.set(x,y,z),Blocks.STONE.defaultBlockState(),false);
            }
            TrunkSurface.place(c,guide);
        }
        for(int i:new int[]{2,1,3}) {
            ChunkAccess[] parts=new ChunkAccess[9];
            System.arraycopy(chunks,i-1,parts,3,3);
            assertTrue(TrunkTunnel.finish(parts,net,(i-1)*16,0));
            assertEquals(3,net.roadPriority(i-1,0));
        }
        int lights=0,portals=0;
        for(int x=2;x<=45;x++) {
            var c=chunks[(x>>4)+1];
            boolean portal=x==2 || x==45;
            for(int a=-4;a<=4;a++) {
                int z=8+a,h=Math.abs(a)<=2?7:Math.abs(a)==3?6:5;
                var surface=c.getBlockState(p.set(x,70,z));
                assertFalse(surface.isAir() || surface.is(Blocks.GRASS_BLOCK) || surface.is(Blocks.POLISHED_DEEPSLATE));
                for(int y=71;y<70+h;y++) assertTrue(p.set(x,y,z).toString(),c.getBlockState(p).isAir());
                var light=c.getBlockState(p.set(x,70+h,z));
                boolean lamp=a==0 && (x+16)%12==0 || portal && Math.abs(a)==2;
                if(lamp) {
                    assertTrue(light.is(Blocks.LANTERN));
                    assertTrue(light.getValue(LanternBlock.HANGING));
                    lights++;
                } else assertTrue(light.isAir());
                var roof=c.getBlockState(p.set(x,71+h,z));
                assertFalse(roof.isAir() || roof.is(Blocks.STONE));
                assertEquals(portal,roof.is(Blocks.SMOOTH_STONE));
            }
            for(int z:new int[]{3,13}) for(int y=70;y<=76;y++) {
                var wall=c.getBlockState(p.set(x,y,z));
                assertFalse(wall.isAir() || wall.is(Blocks.STONE));
                assertEquals(portal,wall.is(Blocks.SMOOTH_STONE));
            }
            if(c.getBlockState(p.set(x,78,8)).is(Blocks.SMOOTH_STONE)) portals++;
        }
        assertEquals(2,portals);
        assertEquals(8,lights);
        assertTrue(chunks[1].getBlockState(p.set(1,78,8)).isAir());
        assertTrue(chunks[3].getBlockState(p.set(46,78,8)).isAir());
    }
}
