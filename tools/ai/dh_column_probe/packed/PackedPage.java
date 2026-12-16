package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.*;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.zip.CRC32;

/** Offline probe. Coordinates are relative to a 64 x 64 group and absolute Y.
 * Work buffers are private to one builder. The production geometry pass is shared. */
final class PackedPage implements DhGroundObjectFaceSink {
    static final int STRIDE=16, HEADER=48, LIMIT=DhGroundObjectMeshBuild.MAX_VERTICES/6;
    static final int MAGIC=0x51445031;
    static final ByteOrder ORDER=ByteOrder.LITTLE_ENDIAN;
    private final ByteBuffer[] data = {buffer(),buffer()};
    private final ByteBuffer head=ByteBuffer.allocate(HEADER).order(ORDER);
    private final CRC32 crc=new CRC32();
    private static ByteBuffer buffer(){return ByteBuffer.allocateDirect(STRIDE*LIMIT).order(ORDER);}
    private int count;
    ByteBuffer lane(int i){return data[i].duplicate().order(ORDER);}
    int bytes(){return count*STRIDE;}

    void begin(){
        count=0;
        for(var b:data)b.clear();
    }
    void finish(){
        for(var b:data)b.flip();
    }
    void make(DhGroundObjectChunk[] chunks){
        begin();
        DhGroundObjectGeometry.build(chunks,()->false,this);
        finish();
    }
    @Override public void quad(int a,int p,int u,int v,int x,int y,int color,int kind) {
        throw new AssertionError("lighting missing");
    }
    @Override public void quadLit(int a,int p,int u,int v,int x,int y,int color,int kind,int light,int ao) {
        if(count>=LIMIT)throw new IllegalArgumentException("budget");
        if(a<0 || a>5 || u<0 || x>64 || u>=x || v>=y || (light&~255)!=0 || (ao&~15)!=0
                || (kind&~15)!=0)throw new IllegalArgumentException("quad");
        boolean up=a==2||a==3;
        int yy=up?p:v, top=up?p:y;
        int q=up?v:p, end=up?y:p;
        if(yy<Short.MIN_VALUE || top>Short.MAX_VALUE || q<0 || end>64)
            throw new IllegalArgumentException("range");
        // Store axis, two local intervals, two signed heights, colour, face AO and light.
        data[kind==DhGroundObjectChunk.WATER?1:0]
            .putInt(u | x<<7 | q<<14 | end<<21 | a<<28)
            .putInt((yy&65535) | top<<16)
            .putInt((color&0xffffff) | kind<<24 | ao<<28).putInt(light);
        count++;
    }
    private int digest(){
        crc.reset();
        for(var b:data)crc.update(b.duplicate());
        return (int)crc.getValue();
    }

    // The index supplies the expected source revision and local material signature.
    // Never trust a file that only proves that its own payload is intact.
    void write(FileChannel out,long key,int mask,long stamp,long assets) throws IOException {
        head.clear();
        head.putInt(MAGIC).putLong(key).putInt(mask).putLong(stamp).putLong(assets)
            .putInt(data[0].remaining()).putInt(data[1].remaining()).putInt(digest());
        crc.reset();crc.update(head.array(),0,HEADER-4);
        head.putInt((int)crc.getValue()).flip();
        while(head.hasRemaining())out.write(head);
        for(int i=0;i<2;i++){
            var b=lane(i);
            while(b.hasRemaining())out.write(b);
        }
    }

    void read(FileChannel in,long at,long key,int mask,long stamp,long assets) throws IOException {
        head.clear();
        readExact(in,head,at);
        crc.reset();crc.update(head.array(),0,HEADER-4);
        if(head.getInt()!=MAGIC || head.getLong()!=key || head.getInt()!=mask ||
                head.getLong()!=stamp || head.getLong()!=assets)throw new IOException("stale");
        int solid=head.getInt(), water=head.getInt(), expected=head.getInt();
        if(head.getInt()!=(int)crc.getValue() || solid<0 || water<0 || (solid+ (long)water)>STRIDE*LIMIT
                || ((solid|water)&15)!=0)throw new IOException("header");
        data[0].clear().limit(solid);
        data[1].clear().limit(water);
        readExact(in,data[0],at+HEADER);
        readExact(in,data[1],at+HEADER+solid);
        if(digest()!=expected) throw new IOException("checksum");
        count=(solid+water)/STRIDE;
    }

    private static void readExact(FileChannel in,ByteBuffer b,long off) throws IOException {
        while(b.hasRemaining())if(in.read(b,off+b.position())<=0) throw new EOFException("short page");
        b.flip();
    }
}
