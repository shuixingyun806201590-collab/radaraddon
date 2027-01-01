package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import com.yourname.radaraddon.worldgen.continent.WonderLandmark;
import com.yourname.radaraddon.worldgen.continent.WonderMesh;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.dhground.DhGroundTile.*;

public class FarMeshV2Test {
    private static DhGroundTile plateau(int tier, int y) {
        short[] heights = new short[LATTICE*LATTICE], corners = new short[CORNERS*CORNERS];
        Arrays.fill(heights, (short)y);
        Arrays.fill(corners, (short)y);
        return new DhGroundTile(tier,0,0,(short)63,(short)-64,heights,new short[N*N],
                new short[256],new byte[2*DhGroundColours.SAMPLES],null,corners);
    }

    private static final DhGroundEnvelope PLAIN = new DhGroundEnvelope() {
        public boolean feature(WonderMesh mesh,int x,int z,int r) { return false; }
        public int surface(WonderMesh mesh,int x,int z,int estimate) { return estimate; }
    };

    @Test public void quietWaterAndPlainsHaveNoSecondarySamples() {
        for (int tier=0; tier<TIERS; tier++) {
            assertNull(DhGroundEnvelope.refine(plateau(tier,72),null,PLAIN,null));
            var floor=plateau(tier,20);
            floor.heights[at(1,1)]=43;
            assertNull(DhGroundEnvelope.refine(floor,null,PLAIN,null));
        }
    }

    @Test public void steepCentresAndAnalyticOutcropsSurviveInActualTriangles() {
        for (int tier=0; tier<=2; tier++) {
            var tile=plateau(tier,75);
            int c=tile.cell(), peakX=c*3+c/4, peakZ=c*3+c/4;
            tile.heights[at(1,1)]=125;
            tile.corners[5*CORNERS+6]=137;
            DhGroundEnvelope field = new DhGroundEnvelope() {
                public boolean feature(WonderMesh mesh,int x,int z,int r) {
                    return Math.max(Math.abs(x-peakX),Math.abs(z-peakZ))<=r;
                }
                public int surface(WonderMesh mesh,int x,int z,int estimate) {
                    return x==peakX && z==peakZ ? 159 : estimate;
                }
            };
            var fine=tile.withFine(DhGroundEnvelope.refine(tile,null,field,null));
            assertTrue(fine.fine.split(1,1));
            assertTrue(fine.fine.split(3,3));
            assertTrue(fine.fine.split(4,5));
            for (int level=0; level<4; level++)
                assertEquals(159,DhGroundFineSurface.maximum(fine,3,3,level));
            assertEquals(125,DhGroundFineSurface.maximum(fine,1,1,1));
            assertEquals(75,DhGroundFineSurface.maximum(fine,6,6,1));
            assertTrue(DhGroundFineSurface.surface(fine,1.5,1.5)>=126-1.5);
            assertTrue(DhGroundFineSurface.surface(fine,3.25,3.25)>=160-1.5);
            assertTrue(DhGroundFineSurface.surface(fine,4,5)>=138-1.5);
            // Equal mean and centre but the old diagonal passed 20 blocks under it.
            assertTrue(DhGroundMeshMath.fanNeeded(80,120,120,80,100,c));
        }
    }

    @Test public void paletteAndMaterialAreIndependentBytesOnDiskAndWire() throws Exception {
        assertFalse(DhGroundChannelVersion.accepts("16"));
        assertFalse(DhGroundChannelVersion.accepts("17"));
        assertTrue(DhGroundChannelVersion.accepts("18"));
        assertTrue(DhGroundDiskCache.VERSION>2);
        var tile=plateau(2,72);
        for (int i=0;i<tile.palette.length;i++) tile.palette[i]=(short)(i+300);
        for (int k=0;k<DhGroundColours.SAMPLES;k++) {
            DhGroundColours.put(tile.colours,k,k&255,(k*7)&255);
            assertEquals(k&255,DhGroundColours.palette(tile.colours,k));
            assertEquals((k*7)&255,DhGroundColours.kind(tile.colours,k));
        }
        assertFalse(DhGroundColours.wet(DhGroundMaterial.MORAINE));
        assertTrue(DhGroundColours.wet(7));
        var cached=DhGroundDiskCache.decode(DhGroundDiskCache.encode(tile));
        assertArrayEquals(tile.colours,cached.colours);
        assertArrayEquals(tile.palette,cached.palette);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            DhGroundTilesPacket.encode(new DhGroundTilesPacket(7,new DhGroundTile[]{tile}),buf);
            var decoded=DhGroundTilesPacket.decode(buf);
            assertArrayEquals(tile.colours,decoded.tiles[0].colours);
            assertArrayEquals(tile.palette,decoded.tiles[0].palette);
            assertEquals(0,buf.readableBytes());
        } finally { buf.release(); }
    }

    @Test public void landmarksAndBridgesUseASingleBoundedCatalogue() {
        var bridge=new TrunkBridgeSpan(-127,905,800,900,128,68,TrunkBridgeSpan.H2);
        var site=new WonderLandmark(63,2,100,3,480,123,7,99,8,66,111,46);
        var packet=new DhGroundLandscapePacket(42,new TrunkBridgeSpan[]{bridge},new WonderLandmark[]{site});
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            DhGroundLandscapePacket.encode(packet,buf);
            var decoded=DhGroundLandscapePacket.decode(buf);
            assertEquals(42,decoded.fingerprint());
            assertEquals(site,decoded.sites()[0]);
            assertEquals(bridge,decoded.spans()[0]);
            assertEquals(0,buf.readableBytes());
        } finally { buf.release(); }
    }
}
