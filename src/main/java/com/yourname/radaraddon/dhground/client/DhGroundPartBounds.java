package com.yourname.radaraddon.dhground.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.FrustumIntersection;

/** Worker-built bounds of actual uploaded vertices, including the complete LOD morph. */
final class DhGroundPartBounds {
    final float x0, y0, z0, x1, y1, z1;

    private DhGroundPartBounds(float x0, float y0, float z0, float x1, float y1, float z1) {
        this.x0=x0; this.y0=y0; this.z0=z0; this.x1=x1; this.y1=y1; this.z1=z1;
    }

    static DhGroundPartBounds page(int lo, int hi) { return page(lo, hi, 64); }
    static DhGroundPartBounds page(int lo, int hi, int size) { return new DhGroundPartBounds(0, lo, 0, size, hi, size); }

    static DhGroundPartBounds read(ByteBuffer input, int stride) {
        // far_mesh FORMAT: Position(12), UV0(8), Color(4), Normal+padding(4), UV2(4).
        if (stride != 32 || input.remaining() == 0 || input.remaining() % stride != 0) return null;
        ByteBuffer b=input.duplicate().order(ByteOrder.nativeOrder());
        float x0=Float.POSITIVE_INFINITY, y0=x0, z0=x0;
        float x1=Float.NEGATIVE_INFINITY, y1=x1, z1=x1;
        for (int i=b.position(); i<b.limit(); i+=stride) {
            float x=b.getFloat(i), y=b.getFloat(i+4), z=b.getFloat(i+8);
            int code=b.getShort(i+28);
            float morph=b.getShort(i+30)==-1 ? 0 : (code>=8192 ? code-16384 : code)/4f;
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return null;
            x0=Math.min(x0,x); x1=Math.max(x1,x);
            y0=Math.min(y0,Math.min(y,y+morph)); y1=Math.max(y1,Math.max(y,y+morph));
            z0=Math.min(z0,z); z1=Math.max(z1,z);
        }
        return new DhGroundPartBounds(x0,y0,z0,x1,y1,z1);
    }

    boolean visible(FrustumIntersection frustum, float originX, float originZ, float curve, float curveFrom) {
        if (!Float.isFinite(curve) || curve < 0 || !Float.isFinite(curveFrom)) return true;
        // Same float-relative origin as the shader; the greatest corner radius bounds every vertex.
        double rx=Math.max(Math.abs((double)x0+originX),Math.abs((double)x1+originX));
        double rz=Math.max(Math.abs((double)z0+originZ),Math.abs((double)z1+originZ));
        // Sums of finite floats fit comfortably when squared as doubles.
        double past=curve==0 ? 0 : Math.max(Math.sqrt(rx*rx+rz*rz)-Math.max(0,curveFrom),0);
        double sag=past*past*curve;
        double magnitude=Math.max(Math.max(rx,rz),Math.max(Math.abs(y0-sag),Math.abs(y1)));
        float pad=(float)(1.0+magnitude*0.00001); // Float CPU/GPU and clip-edge rounding: prefer drawing extra.
        float lower=(float)(y0-sag)-pad;
        if (!Float.isFinite(lower) || !Float.isFinite(pad)) return true;
        return frustum.testAab(x0-pad,lower,z0-pad,x1+pad,y1+pad,z1+pad);
    }
}
