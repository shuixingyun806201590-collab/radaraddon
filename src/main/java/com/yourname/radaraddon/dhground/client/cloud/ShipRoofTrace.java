package com.yourname.radaraddon.dhground.client.cloud;

import org.joml.Matrix4dc;
import org.joml.primitives.AABBic;

/** Top-down world ray in ship coordinates. Distances remain in world metres, including scaled ships. */
abstract class ShipRoofTrace {
    static final float OPEN = -1e6f;
    abstract int top(int x, int z);
    abstract boolean blocks(int x, int y, int z);

    final float roof(Matrix4dc m, AABBic box, double x, double z, double high, double low) {
        double u = m.m00()*x + m.m10()*high + m.m20()*z + m.m30();
        double v = m.m01()*x + m.m11()*high + m.m21()*z + m.m31();
        double w = m.m02()*x + m.m12()*high + m.m22()*z + m.m32();
        double dx = -m.m10(), dy = -m.m11(), dz = -m.m12();
        // Clip to the local voxel box first. ShipAABB.max is inclusive.
        double enter = 0, end = high-low;
        for (int axis=0; axis<3; axis++) {
            double p = axis==0 ? u : axis==1 ? v : w;
            double d = axis==0 ? dx : axis==1 ? dy : dz;
            int a = axis==0 ? box.minX() : axis==1 ? box.minY() : box.minZ();
            int b = 1 + (axis==0 ? box.maxX() : axis==1 ? box.maxY() : box.maxZ());
            if (Math.abs(d)<1e-10) {
                if (p<a || p>=b) return OPEN;
            } else {
                double t0=(a-p)/d, t1=(b-p)/d;
                enter=Math.max(enter, Math.min(t0,t1));
                end=Math.min(end, Math.max(t0,t1));
            }
        }
        // Upright decks hit a single heightmap texel. On a banked hull, step
        // horizontally between columns, skipping all air above each local top.
        for (int steps=0; steps<256 && enter+1e-7<end; steps++) {
            int bx=(int)Math.floor(u+dx*(enter+1e-7)), bz=(int)Math.floor(w+dz*(enter+1e-7));
            double next=end;
            if (Math.abs(dx)>=1e-10) next=Math.min(next, (bx+(dx>0?1:0)-u)/dx);
            if (Math.abs(dz)>=1e-10) next=Math.min(next, (bz+(dz>0?1:0)-w)/dz);
            int cap=Math.min(top(bx,bz),box.maxY());
            if (cap>=box.minY()) {
                double start=enter;
                if (dy < -1e-10) start=Math.max(start,(cap+1-v)/dy);
                if (start+1e-7<next) {
                    int by=(int)Math.floor(v+dy*(start+1e-7));
                    // A horizontal step can enter below an overhang. Only then
                    // check occupied voxels instead of treating the hull as solid.
                    while (by>=box.minY() && by<=cap && start+1e-7<next) {
                        if (by==cap || blocks(bx,by,bz)) return (float)(high-start);
                        if (Math.abs(dy)<1e-10) break;
                        start=(by+(dy>0?1:0)-v)/dy;
                        by+=dy>0?1:-1;
                    }
                }
            }
            enter=next;
        }
        return OPEN;
    }
}
