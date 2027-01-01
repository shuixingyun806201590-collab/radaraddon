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
    private static int[] strips(TrunkBridgeSpan span,int distance) {
        var page=new DhGroundProxyGeometry(0,-distance,true,false,k->null);
        new DhGroundBridgeProxy(page).bake(new TrunkBridgeSpan[]{span});
        int[] words=page.finish()[0].words();
        assertTrue(words.length<=4*DhGroundBridgeProxy.MAX_QUADS);
        for(int i=0;i<words.length;i+=4) {
            words[i]-=distance<<16;
            words[i+1]-=distance<<16;
        }
        return words;
    }

    // Check the packed coordinates and quarter-block widths consumed by far_mesh.vsh.
    private static void beam(int[] words,int x,int y,int z,int u,int v,int w,int quarters,int rgb) {
        for(int i=0;i<words.length;i+=4) {
            if(words[i]!=(x&65535|z<<16) || words[i+1]!=(u&65535|w<<16))continue;
            if(words[i+2]!=(y*4&65535|v*4<<16))continue;
            if(words[i+3]==(224+quarters<<24|rgb))return;
        }
        fail("Missing beam from "+x+","+y+","+z+" to "+u+","+v+","+w);
    }

    @Test public void projectedDeckHasTheSameOutsideEdgesAsItsBlocks() {
        for(int kind=1;kind<=6;kind++)for(int z:new int[]{0,82}) {
            var s=new TrunkBridgeSpan(0,0,188,z,108,65,kind);
            int[] words=strips(s,1000);
            int width=kind<=3?17:kind!=6 && z!=0?13:11;
            assertEquals(width,(words[3]>>>24)-201);
            assertEquals(2*s.deckHalfWidth()+1,width);
        }
    }

    @Test public void pairedCableTowersKeepOpenCentresAndExactStayAnchors() {
        for(int length:new int[]{164,181,607}) {
            var s=new TrunkBridgeSpan(0,0,length,0,108,65,TrunkBridgeSpan.H2);
            int[] words=strips(s,1000);
            assertEquals(65*4,words.length);
            for(int i=0;i<words.length;i+=4) {
                assertFalse("no centre pier",words[i]==words[i+1] && (words[i]>>16)==0);
                assertTrue((short)(words[i+2]>>16)<=4*148);
            }
            for(int tower=0;tower<2;tower++) {
                int x=s.pierAlong(tower);
                beam(words,x,134,-5,x,134,5,8,0xbbb9b2);
                beam(words,x,145,-3,x,145,3,8,0xbbb9b2);
                for(int side:new int[]{-1,1}) {
                    for(int dir:new int[]{-1,1})
                        beam(words,x+dir*10,110,9*side,x+dir*40,110,9*side,6,0xbbb9b2);
                    beam(words,x,-64,7*side,x,40,7*side,12,0xbbb9b2);
                    beam(words,x,40,7*side,x,108,10*side,12,0xbbb9b2);
                    beam(words,x,108,10*side,x,115,10*side,12,0xbbb9b2);
                    for (int i=0;i<7;i++) {
                        int h=20+3*i, last=i==0?7:h-3;
                        beam(words,x,108+last,side*(TrunkBridgeSpan.towerSide(last)+1),
                                x,108+h,side*(TrunkBridgeSpan.towerSide(h)+1),12,0xbbb9b2);
                    }
                    beam(words,x,146,2*side,x,147,side,8,0xbbb9b2);
                    beam(words,x,147,side,x,148,side,4,0xdf4239);
                }
            }
        }
    }

    @Test public void uniqueSocketAnchorsSurviveLoadedColumnsAndDistanceChanges() {
        for (int[] end:new int[][]{{180,0},{0,-210},{167,137},{-232,-105}}) {
            var s=new TrunkBridgeSpan(-192,-143,end[0]-192,end[1]-143,90,65,TrunkBridgeSpan.H2);
            for(int distance:new int[]{0,180,1000,1501,3001,4100}) {
                int cx=-251,cz=-143-distance;
                int[] words=DhGroundStayBatch.build(new TrunkBridgeSpan[]{s},cx,cz).words();
                assertEquals(60*4,words.length);
                int[] structure=strips(s,distance);
                assertEquals(65*4,structure.length);
                int at=0;
                for(int tower=0;tower<2;tower++) {
                    int p=s.pierAlong(tower);
                    for(int side:new int[]{-1,1})for(int dir:new int[]{-1,1})for(int j=0;j<7;j++) {
                        int h=20+3*j,offset=side*(TrunkBridgeSpan.towerSide(h)+1);
                        int q=p+dir*(10+5*j);
                        int prev=j==0?7:h-3,from=side*(TrunkBridgeSpan.towerSide(prev)+1);
                        beam(structure,s.blockX(p,from),s.deckY()+prev,s.blockZ(p,from),
                                s.blockX(p,offset),s.deckY()+h,s.blockZ(p,offset),12,0xbbb9b2);
                        if(j==0) {
                            int last=p+dir*40;
                            beam(structure,s.blockX(q,9*side),92,s.blockZ(q,9*side),
                                    s.blockX(last,9*side),92,s.blockZ(last,9*side),6,0xbbb9b2);
                        }
                        assertEquals(s.blockX(p,offset),cx+(short)words[at]);
                        assertEquals(s.blockZ(p,offset),cz+(words[at]>>16));
                        assertEquals(s.blockX(q,9*side),cx+(short)words[at+1]);
                        assertEquals(s.blockZ(q,9*side),cz+(words[at+1]>>16));
                        assertEquals(90+h,(short)words[at+2]);
                        assertEquals(92,words[at+2]>>16);
                        assertEquals(j<<24|0xdbdcda,words[at+3]);
                        at+=4;
                    }
                    for (int side : new int[]{-1,1}) {
                        assertEquals(s.blockX(p,side*10),cx+(short)words[at]);
                        assertEquals(s.blockZ(p,side*10),cz+(words[at]>>16));
                        assertEquals(s.blockX(p,side*7),cx+(short)words[at+1]);
                        assertEquals(s.blockZ(p,side*7),cz+(words[at+1]>>16));
                        assertEquals(90,(short)words[at+2]);
                        assertEquals(22,words[at+2]>>16);
                        assertEquals(7,words[at+3]>>>24);
                        at+=4;
                    }
                }
            }
        }
    }

    @Test public void cablePageKeepsWholeNearestTowersAndHasNoNonCableFallback() {
        var other=new TrunkBridgeSpan(0,0,180,0,90,65,TrunkBridgeSpan.H1);
        var near=new TrunkBridgeSpan(0,0,180,0,90,65,TrunkBridgeSpan.H2);
        assertNull(DhGroundStayBatch.build(new TrunkBridgeSpan[]{other},0,0));
        assertNull(DhGroundStayBatch.build(new TrunkBridgeSpan[]{near},0,5000));
        var catalogue=new TrunkBridgeSpan[8192];
        Arrays.fill(catalogue,new TrunkBridgeSpan(0,900,180,900,110,65,TrunkBridgeSpan.H2));
        catalogue[8191]=near;
        int[] words=DhGroundStayBatch.build(catalogue,0,0).words();
        assertTrue(words.length*4<=128*1024);
        assertEquals(0,words.length%(4*30));
        assertEquals(110,(short)words[2]);
        int[] flat=DhGroundStayBatch.triangles(words);
        int[] corners={0,1,2,2,1,3};
        for(int i=0;i<6;i++) {
            assertEquals(corners[i],(flat[4*i+3]>>28)-1);
            assertEquals(words[3],flat[4*i+3]&0xfffffff);
        }
    }

    @Test public void diagonalRailPanelsUseTwelveMetres() {
        for(int type:new int[]{TrunkBridgeSpan.R1,TrunkBridgeSpan.R2}) {
            var s=new TrunkBridgeSpan(0,0,-90,120,100,45,type);
            int[] words=strips(s,1000);
            int r=s.deckHalfWidth();
            assertEquals(6,r);
            for(int q:new int[]{0,s.length()})for(int side:new int[]{-1,1}) {
                int x=s.blockX(q,r*side),z=s.blockZ(q,r*side);
                beam(words,x,-64,z,x,107,z,6,0x525960);
            }
            beam(words,s.blockX(0,r),107,s.blockZ(0,r),s.blockX(12,r),100,s.blockZ(12,r),4,0x525960);
            beam(words,s.blockX(12,r),100,s.blockZ(12,r),s.blockX(24,r),107,s.blockZ(24,r),4,0x525960);
            int p=s.pierAlong(0);
            beam(words,s.blockX(p,0),-64,s.blockZ(p,0),s.blockX(p,0),100,s.blockZ(p,0),17,0xbbb9b2);
        }
    }

    @Test public void bothRailSpansHaveOneBlockChordsAndEightMetreWarrenPanels() {
        for(int type:new int[]{TrunkBridgeSpan.R1,TrunkBridgeSpan.R2}) {
            for(int length:new int[]{64,117,224}) {
                var s=new TrunkBridgeSpan(0,0,length,0,100,45,type);
                int[] words=strips(s,1000);
                for(int i=3;i<words.length;i+=4) {
                    int rgb=words[i]&0xffffff;
                    assertTrue(rgb==0x525960 || rgb==0xbbb9b2);
                }
                for(int side:new int[]{-1,1}) {
                    int z=side*s.deckHalfWidth();
                    assertEquals(5,Math.abs(z));
                    for(int q:new int[]{0,length})beam(words,q,-64,z,q,107,z,6,0x525960);
                    beam(words,0,107,z,length,107,z,4,0x525960);
                    for(int a=0;a<length;a+=8) {
                        int b=Math.min(length,a+8);
                        int step=b%16;
                        int h=107-Math.round(7*Math.min(step,16-step)/8f);
                        beam(words,a,a%16==0?107:100,z,b,h,z,4,0x525960);
                    }
                }
            }
            for(int distance:new int[]{1000,1700,3300})for(int n:new int[]{241,607,2000,13500})
                assertTrue(strips(new TrunkBridgeSpan(0,0,n,0,100,45,type),distance).length<=300);
        }
    }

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
