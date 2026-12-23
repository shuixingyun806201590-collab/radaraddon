package com.yourname.radaraddon.gps;

import java.util.Arrays;
import java.nio.file.*;

public final class MapChecks {
    static GpsTileData data(int index,int value,byte rank) {
        int[] colors=new int[65536];
        short[] heights=new short[65536];
        byte[] quality=new byte[65536];
        Arrays.fill(heights,Short.MIN_VALUE);
        for (int i=index;i<colors.length;i+=3) {
            colors[i]=0xff001000+value+i;
            heights[i]=(short)(i%250);
            quality[i]=rank;
        }
        return new GpsTileData(0,0,0,colors,heights,quality,new long[]{value,0,0,0});
    }

    public static void main(String[] args) throws Exception {
        GpsTileData a=data(0,1,(byte)4), b=data(1,2,(byte)2);
        var m=GpsTileCodec.merge(a,b);
        assert m.quality()[0]==4 && m.quality()[1]==2 && m.chunkMask()[0]==3;
        m.colors()[0]=0;
        assert a.colors()[0]!=0 && b.quality()[0]==0;
        Path dir=Files.createTempDirectory("gps90"), f=dir.resolve("tile.bin");
        try {
            GpsTileCodec.write(f,a);
            GpsTileCodec.write(f,b);
            var read=GpsTileCodec.read(f,0,0,0);
            var expected=GpsTileCodec.merge(a,b);
            assert Arrays.equals(read.colors(),expected.colors());
            assert Arrays.equals(read.quality(),expected.quality());
            assert Arrays.equals(read.heights(),expected.heights());
            assert Arrays.equals(read.chunkMask(),expected.chunkMask());
            byte[] broken=Files.readAllBytes(f);
            broken[broken.length/2]^=1;
            Files.write(f,broken);
            try { GpsTileCodec.read(f,0,0,0); throw new AssertionError("CRC"); }
            catch(java.io.IOException expectedError){}
        } finally {Files.deleteIfExists(f); Files.deleteIfExists(dir);}
        System.out.println("PASS map copy isolation, quality, atomic roundtrip, checksum");
    }
}
