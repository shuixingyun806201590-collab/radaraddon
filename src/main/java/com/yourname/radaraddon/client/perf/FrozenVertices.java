package com.yourname.radaraddon.client.perf;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Frozen NEW_ENTITY vertices. Work in small contiguous batches, never sharing a mutable output between draws. */
public final class FrozenVertices {
    public static final int STRIDE = 36;
    private final int[] words;

    public FrozenVertices(ByteBuffer source) {
        if (source.remaining() == 0 || source.remaining() % (4*STRIDE) != 0)
            throw new IllegalArgumentException("Expected whole NEW_ENTITY quads");
        words = new int[source.remaining()/4];
        source.duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(words);
    }

    public int count() { return words.length/9; }

    public void transform(Matrix4f m, Matrix3f n, int light, int start, int count, ByteBuffer dest) {
        if (start < 0 || count < 0 || start > count()-count || dest.capacity()/STRIDE < count)
            throw new IndexOutOfBoundsException();
        dest.clear().order(ByteOrder.LITTLE_ENDIAN);
        int block = light & 65535, sky = light >>> 16;
        int last = 0, mapped = 0;
        for (int i=start*9,end=i+count*9;i<end;i+=9) {
            float x=Float.intBitsToFloat(words[i]),y=Float.intBitsToFloat(words[i+1]),z=Float.intBitsToFloat(words[i+2]);
            dest.putFloat(m.m00()*x + m.m10()*y + m.m20()*z + m.m30());
            dest.putFloat(m.m01()*x + m.m11()*y + m.m21()*z + m.m31());
            dest.putFloat(m.m02()*x + m.m12()*y + m.m22()*z + m.m32());
            dest.putInt(words[i+3]).putInt(words[i+4]).putInt(words[i+5]).putInt(words[i+6]);
            int baked=words[i+7];
            dest.putInt(Math.max(block,baked&65535) | Math.max(sky,baked>>>16)<<16);
            int normal=words[i+8]&0xffffff;
            if(normal!=last) {
                last=normal;
                float nx=(byte)normal,ny=(byte)(normal>>>8),nz=(byte)(normal>>>16);
                mapped=pack(n.m00()*nx+n.m10()*ny+n.m20()*nz)
                        | pack(n.m01()*nx+n.m11()*ny+n.m21()*nz)<<8
                        | pack(n.m02()*nx+n.m12()*ny+n.m22()*nz)<<16;
            }
            dest.putInt(mapped);
        }
        dest.flip();
    }

    private static int pack(float v) { return Math.max(-127,Math.min(127,Math.round(v))) & 255; }
}
