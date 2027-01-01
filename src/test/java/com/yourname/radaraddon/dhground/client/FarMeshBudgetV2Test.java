package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.dhground.DhGroundCover;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import java.util.Arrays;
import java.util.HashSet;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.dhground.DhGroundTile.*;

public class FarMeshBudgetV2Test {
    @Test public void bridgeTypesFitInOneExistingPage() {
        var page=new DhGroundProxyGeometry(0,0,true,false,k->null);
        var proxy=new DhGroundBridgeProxy(page);
        int quads=0;
        for (int kind=1;kind<=6;kind++) {
            int n=proxy.build(new TrunkBridgeSpan(2300,0,kind==2?3150:2410,30,128,68,kind));
            assertTrue(n>4 && 2*n<=150);
            quads+=n;
        }
        var out=page.finish();
        assertEquals(4*quads,out[0].words().length);
        for (int i=1;i<out.length;i++) assertNull(out[i]);
    }

    @Test public void forwardPromotionExchangesCompleteSiblingGroupsAtFixedCost() {
        long target=key(2,5,0), rear=key(2,-6,0);
        long[] before={target,child(rear,0),child(rear,1),child(rear,2),child(rear,3)};
        assertTrue(DhGroundCover.cone(1799,0,100,0));
        assertFalse(DhGroundCover.cone(1801,0,100,0));
        assertSame(before,DhGroundRingPlanner.promote(before,1,3,0,0,0,0));
        var after=DhGroundRingPlanner.promote(before,1,3,0,0,90,0);
        var keys=new HashSet<Long>();
        for (long k:after) assertTrue(keys.add(k));
        assertEquals(before.length,keys.size());
        assertTrue(keys.contains(rear));
        for (int i=0;i<4;i++) assertTrue(keys.contains(child(target,i)));
        for (long spent:new long[]{0,500_000,2_000_000})
            assertTrue(DhGroundUploadPacer.budget(1_000_000,spent)<=1_000_000);
    }

    @Test public void partReuseIgnoresOnlyTheSkippedNormalPadding() {
        var bytes=java.nio.ByteBuffer.allocateDirect(4+6*32+8);
        bytes.position(4).limit(4+6*32);
        long clean=DhGroundMeshPart.hash(bytes);
        for (int i=0;i<6;i++) bytes.put(4+i*32+27,(byte)(i+1));
        assertEquals(clean,DhGroundMeshPart.hash(bytes.asReadOnlyBuffer()));
        assertEquals(clean,DhGroundMeshPart.hash(bytes));
        assertEquals(4,bytes.position());
        assertEquals(4+6*32,bytes.limit());
        for (int i=0;i<6;i++) assertEquals(0,bytes.get(4+i*32+27));
        for (int attribute:new int[]{26,28}) {
            bytes.put(4+attribute,(byte)1);
            assertNotEquals(clean,DhGroundMeshPart.hash(bytes));
            bytes.put(4+attribute,(byte)0);
        }
    }

    @Test public void actualUploadedVerticesReduceFlatLandWithoutClippingPeaks() {
        short[] heights=new short[LATTICE*LATTICE], corners=new short[CORNERS*CORNERS];
        Arrays.fill(heights,(short)90);
        Arrays.fill(corners,(short)90);
        var tile=new DhGroundTile(1,0,0,(short)63,(short)-64,heights,new short[N*N],
                new short[]{0},new byte[2048],null,corners);
        BufferBuilder builder=new BufferBuilder(65536);
        for (int test=0;test<=1;test++) {
            if (test==1) heights[at(2,3)]=177;
            builder.begin(VertexFormat.Mode.TRIANGLES,DhGroundMeshShader.FORMAT);
            DhGroundMeshBuild.tile(builder,tile,0,0,0,false,false,k->true,null,0);
            var rendered=builder.end();
            try {
                assertTrue(rendered.drawState().vertexCount()<=6*N*N);
                var bounds=DhGroundPartBounds.read(rendered.vertexBuffer(),DhGroundMeshShader.FORMAT.getVertexSize());
                assertNotNull(bounds);
                if (test==1) assertTrue(bounds.y1>=178-1.5 && bounds.y1<=179);
                else assertTrue(rendered.drawState().vertexCount()<=6*N*N*.85);
                var bytes=rendered.vertexBuffer().order(java.nio.ByteOrder.nativeOrder());
                byte[] original=new byte[bytes.remaining()];
                bytes.duplicate().get(original);
                // Different previous contents in skipped padding must never prevent sharing.
                for (int i=27;i<original.length;i+=32) {
                    bytes.put(i,(byte)(i/32));
                    original[i]=0;
                }
                var mesh=DhGroundIndexed.pack(bytes);
                assertNotNull(mesh);
                assertTrue(mesh.vertices()<6*N*N);
                assertTrue(mesh.bytes()<32*6*N*N);
                for (int i=0;i<mesh.indices();i++) {
                    int position=Short.toUnsignedInt(bytes.getShort(mesh.offset()+2*i));
                    assertTrue(position<mesh.vertices());
                    for (int k=0;k<32;k++) assertEquals(original[i*32+k],bytes.get(position*32+k));
                }
            } finally { rendered.release(); }
        }
    }
}
