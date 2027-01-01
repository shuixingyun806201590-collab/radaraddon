package com.yourname.radaraddon.dhground.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Lossless vertex reuse. Each complete 32-byte attribute tuple is a key. Thus two vertices on a
 * UV, light, correction or water boundary cannot bleed into one another. Pack inside the worker's
 * existing RenderedBuffer, which remains the only owner. One GL3.3 upload, one indexed draw.
 */
record DhGroundIndexed(int vertices, int indices) {
    private static final int STRIDE=32, LIMIT=65535;

    static DhGroundIndexed pack(ByteBuffer input) {
        int count=input.remaining()/STRIDE;
        if (input.remaining()%STRIDE!=0 || count<6 || count>LIMIT || input.isReadOnly()) return null;
        ByteBuffer data=input.slice().order(ByteOrder.nativeOrder());
        int buckets=Integer.highestOneBit(count*3-1);
        DhGroundMeshScratch work=DhGroundMeshScratch.current();
        if (work.vertexTable.length<buckets) work.vertexTable=new int[buckets];
        else Arrays.fill(work.vertexTable,0,buckets,0);
        if (work.indexStream.length<count) work.indexStream=new short[buckets];
        int[] table=work.vertexTable;
        short[] stream=work.indexStream;
        int unique=0;
        for (int n=0; n<count; n++) {
            int at=n*STRIDE;
            // Attribute bytes [24..26] hold the normal. The builder skips byte 27, leaving
            // arbitrary old buffer contents. Give identical vertices one canonical key.
            data.put(at+27,(byte)0);
            long a=data.getLong(at), b=data.getLong(at+8), c=data.getLong(at+16), d=data.getLong(at+24);
            long hash=a*0x9e3779b97f4a7c15L+b*0xc2b2ae3d27d4eb4fL+c*0x165667b19e3779f9L+d;
            hash=(hash^(hash>>>30))*0xbf58476d1ce4e5b9L;
            int slot=(int)(hash^(hash>>>32))&(buckets-1);
            for (;;) {
                int key=table[slot]-1;
                if (key<0) {
                    // Store source offsets. No attribute byte is overwritten until we know this pays off.
                    table[slot]=n+1;
                    stream[n]=(short)unique++;
                    break;
                }
                int other=key*STRIDE;
                if (a==data.getLong(other) && b==data.getLong(other+8)
                        && c==data.getLong(other+16) && d==data.getLong(other+24)) {
                    stream[n]=stream[key];
                    break;
                }
                slot=(slot+1)&(buckets-1);
            }
        }
        if (unique*STRIDE+count*2>=input.remaining()) return null;
        int dst=0;
        for (int n=0; n<count; n++) {
            if ((stream[n]&65535)!=dst) continue;
            if (n!=dst) for (int i=0; i<STRIDE; i+=8) data.putLong(dst*STRIDE+i,data.getLong(n*STRIDE+i));
            dst++;
        }
        data.position(unique*STRIDE).asShortBuffer().put(stream,0,count);
        return new DhGroundIndexed(unique,count);
    }

    int bytes() { return vertices*STRIDE+indices*2; }
    int offset() { return vertices*STRIDE; }
}
