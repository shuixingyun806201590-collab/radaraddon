package com.yourname.radaraddon.client.screen;

import java.util.Arrays;

/**
 * Pure CPU drafting pass. Inputs are detached model quads in 1/16 block units.
 * No resource, GL or game objects are touched on the worker.
 */
final class TechProjection {
    static final int WIDTH = 1024, HEIGHT = 640;
    static final int MAX_FACES = 8192;
    // The lower right tile is outside all three view crops.
    static final int MARK_X = 768, MARK_Y = 256, MARK_SIZE = 192;
    static final int AMBER = 0xffe8b84a;
    int yaw = -38, pitch = 34;

    private float[] points = new float[512 * 12];
    private int count;
    private final float[] low = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
    private final float[] high = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
    int[] pixels;
    float length, span, height;
    // Atlas crop for each orthographic view, in plan / section / isometric order.
    final int[] u = new int[3], v = new int[3], w = new int[3], h = new int[3];

    int faces() { return count / 12; }

    void quad(float[] vertices) {
        if (faces() >= MAX_FACES) throw new IllegalArgumentException("Blueprint exceeds face budget");
        for (int i = 0; i < 12; i++) {
            if (!Float.isFinite(vertices[i]) || Math.abs(vertices[i]) > 16384) return;
        }
        if (count == points.length) points = Arrays.copyOf(points, count * 2);
        for (int i = 0; i < 12; i++) {
            float value = vertices[i];
            points[count++] = value;
            int axis = i % 3;
            low[axis] = Math.min(low[axis], value);
            high[axis] = Math.max(high[axis], value);
        }
    }

    void box(float x0, float y0, float z0, float x1, float y1, float z1) {
        quad(new float[]{x0,y0,z0, x0,y1,z0, x1,y1,z0, x1,y0,z0});
        quad(new float[]{x0,y0,z1, x1,y0,z1, x1,y1,z1, x0,y1,z1});
        quad(new float[]{x0,y0,z0, x1,y0,z0, x1,y0,z1, x0,y0,z1});
        quad(new float[]{x0,y1,z0, x0,y1,z1, x1,y1,z1, x1,y1,z0});
        quad(new float[]{x0,y0,z0, x0,y0,z1, x0,y1,z1, x0,y1,z0});
        quad(new float[]{x1,y0,z0, x1,y1,z0, x1,y1,z1, x1,y0,z1});
    }

    // Place an unprojected model within a drawing envelope. No scaling of a rasterized view.
    void place(TechProjection model,float x,float y,float z,float width,float height,float depth) {
        if (model == null || model.count == 0 || model.points == null) return;
        float dx=model.high[0]-model.low[0], dy=model.high[1]-model.low[1], dz=model.high[2]-model.low[2];
        boolean turn=(dx<dz)!=(width<depth);
        float scale=Math.min(Math.min(width/Math.max(.01f,turn?dz:dx),depth/Math.max(.01f,turn?dx:dz)),
                height/Math.max(.01f,dy));
        float[] face=new float[12];
        for(int start=0;start<model.count;start+=12) {
            for(int j=0;j<12;j+=3) {
                float a=model.points[start+j]-model.low[0]-dx/2;
                float b=model.points[start+j+2]-model.low[2]-dz/2;
                face[j]=x+(turn?b:a)*scale;
                face[j+1]=y+(model.points[start+j+1]-model.low[1])*scale;
                face[j+2]=z+(turn?-a:b)*scale;
            }
            quad(face);
        }
    }

    // Missing assets still have a measured drawing board, explicitly labelled as a schematic.
    static TechProjection frame() {
        TechProjection p = new TechProjection();
        for (int y : new int[]{0, 11}) {
            for (int z : new int[]{0, 15}) p.box(0,y,z,32,y+1,z+1);
            for (int x : new int[]{0, 15, 31}) p.box(x,y,0,x+1,y+1,16);
        }
        for (int x : new int[]{0, 15, 31}) {
            for (int z : new int[]{0, 15}) p.box(x,1,z,x+1,11,z+1);
        }
        return p;
    }

    void appendFacing(TechProjection model,net.minecraft.core.Direction facing) {
        if (model==null) return;
        var rotation=com.yourname.radaraddon.cannon.CannonPose.fromNorth(facing);
        var vertex=new org.joml.Vector3f();
        float[] row=new float[12];
        for(int i=0;i<model.count && faces()<MAX_FACES;i+=12){
            for(int j=0;j<12;j+=3){
                vertex.set(model.points[i+j]-8,model.points[i+j+1]-8,model.points[i+j+2]-8).rotate(rotation);
                row[j]=vertex.x+8; row[j+1]=vertex.y+8; row[j+2]=vertex.z+8;
            }
            quad(row);
        }
    }

    void addAt(TechProjection model,int x,int y,int z){
        addPixels(model,x*16,y*16,z*16,MAX_FACES);
    }

    void addPixels(TechProjection model,float x,float y,float z,int budget){
        if(model==null || budget<=0)return;
        float[] row=new float[12];
        int step = 12*Math.max(1,(model.faces()+budget-1)/budget);
        for(int i=0;i<model.count && faces()<MAX_FACES;i+=step){
            for(int j=0;j<12;j+=3){
                row[j]=model.points[i+j]+x;
                row[j+1]=model.points[i+j+1]+y;
                row[j+2]=model.points[i+j+2]+z;
            }
            quad(row);
        }
    }

    void profile(net.minecraft.core.Direction along){
        pixels=new int[WIDTH*HEIGHT];
        float[] projected=new float[count];
        for(int i=0;i<count;i+=3){
            projected[i]=points[i]*along.getStepX()+points[i+2]*along.getStepZ();
            projected[i+1]=-points[i+1];
            projected[i+2]=points[i]*along.getStepZ()-points[i+2]*along.getStepX();
        }
        raster(0,projected);
    }

    TechProjection draw() { return draw(false); }

    TechProjection draw(boolean nuclear) {
        if (count == 0) throw new IllegalStateException("Empty model");
        pixels = new int[WIDTH * HEIGHT];
        if (nuclear) {
            // A shallower slope keeps the full fuselage large when height limits the fit.
            yaw = -28;
            pitch = 22;
            trefoil();
        }
        double az = Math.toRadians(yaw), el = Math.toRadians(pitch);
        float cy = (float)Math.cos(az), sy = (float)Math.sin(az);
        float cp = (float)Math.cos(el), sp = (float)Math.sin(el);
        // Present the major horizontal dimension on the drawing's long axis.
        int major = high[2] - low[2] >= high[0] - low[0] ? 2 : 0;
        length = high[major] - low[major];
        height = high[1] - low[1];
        span = high[2-major] - low[2-major];
        for (int i = 0; i < count; i += 3) {
            float x = points[i] - (low[0] + high[0]) / 2;
            float z = points[i+2] - (low[2] + high[2]) / 2;
            points[i] = major == 2 ? z : x;
            points[i+1] -= (low[1] + high[1]) / 2;
            points[i+2] = major == 2 ? -x : z;
        }
        float[] projected = new float[count];
        for (int view = 0; view < 3; view++) {
            for (int i = 0; i < count; i += 3) {
                float x = points[i], y = points[i+1], z = points[i+2];
                if (view == 0) {
                    projected[i] = x;
                    projected[i+1] = z;
                    projected[i+2] = y;
                } else if (view == 1) {
                    projected[i] = z;
                    projected[i+1] = -y;
                    projected[i+2] = x;
                } else {
                    float front = -sy * x + cy * z;
                    projected[i] = cy * x + sy * z;
                    projected[i+1] = sp * front - cp * y;
                    projected[i+2] = cp * front + sp * y;
                }
            }
            raster(view, projected);
        }
        points = null;
        return this;
    }

    // Rasterize once per atlas, independent of progress tint, zoom and model silhouette.
    private void trefoil() {
        for (int y=0; y<MARK_SIZE; y++) for (int x=0; x<MARK_SIZE; x++) {
            double dx=x+.5-MARK_SIZE/2, dy=y+.5-MARK_SIZE/2;
            double radius=Math.hypot(dx,dy)*96/MARK_SIZE;
            // Fold the three 60-degree sectors around the downward spoke.
            double angle=Math.abs(Math.IEEEremainder(Math.atan2(dx,dy),2*Math.PI/3));
            boolean blade=radius>=14 && radius<=38 && angle<=Math.PI/6;
            boolean stroke=radius<=9 || (radius>=42 && radius<=46)
                    || (blade && (radius<=18 || radius>=34 || radius*(Math.PI/6-angle)<4));
            if (stroke || blade) pixels[MARK_X+x+(MARK_Y+y)*WIDTH] =
                    (stroke ? 0xe0000000 : 0x48000000) | (AMBER & 0xffffff);
        }
    }

    private void raster(int view, float[] p) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < count; i += 3) {
            left = Math.min(left, p[i]); right = Math.max(right, p[i]);
            top = Math.min(top, p[i+1]); bottom = Math.max(bottom, p[i+1]);
        }
        int areaW = view == 1 ? 256 : 768, areaH = view == 2 ? 384 : 256;
        float scale = Math.min((areaW - 6) / Math.max(.001f, right-left),
                               (areaH - 6) / Math.max(.001f, bottom-top));
        int width = w[view] = Math.min(areaW, 6 + (int) Math.ceil((right-left)*scale));
        int rows = h[view] = Math.min(areaH, 6 + (int) Math.ceil((bottom-top)*scale));
        u[view] = view == 1 ? 768 : 0;
        v[view] = view == 2 ? 256 : 0;
        for (int i = 0; i < count; i += 3) {
            p[i] = (p[i] - left) * scale + 3;
            p[i+1] = (p[i+1] - top) * scale + 3;
            p[i+2] *= scale;
        }
        float[] depth = new float[width*rows];
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        int[] winding = view == 1 ? new int[width*rows] : null;
        long samples = 0;
        for (int i = 0; i < count; i += 12) {
            samples += triangle(p, i, i+3, i+6, width, depth, winding);
            samples += triangle(p, i, i+6, i+9, width, depth, winding);
            if (samples > 32_000_000) throw new IllegalArgumentException("Blueprint exceeds raster budget");
        }
        for (int y = 1; y < rows-1; y++) for (int x = 1; x < width-1; x++) {
            int k = x + y*width;
            boolean inside = depth[k] != Float.NEGATIVE_INFINITY;
            boolean silhouette = inside != Float.isFinite(depth[k-1]) || inside != Float.isFinite(depth[k+1])
                    || inside != Float.isFinite(depth[k-width]) || inside != Float.isFinite(depth[k+width]);
            int ink = 0;
            if (winding != null) {
                // Sum oriented intersections from the cut plane to the eye. Overlapping
                // closed solids have nonzero winding and form one union, not XOR holes.
                boolean cut = winding[k] != 0;
                boolean rim = (cut != (winding[k-1] != 0)) || (cut != (winding[k-width] != 0));
                if (rim) ink = 0xff69ffbe;
                else if (cut) ink = ((x+y)%8 < 2) ? 0xff229565 : 0xff08291d;
                else if (silhouette) ink = 0xff176047;
                else if (inside) ink = 0x90082720;
            } else if (silhouette) {
                ink = 0xff63ffc0;
            } else if (inside) {
                // Depth's second derivative is zero across planar faces, even across
                // tessellation seams. Only creases and actual depth jumps get ink.
                float dx = Math.abs(depth[k-1]+depth[k+1]-2*depth[k]);
                float dy = Math.abs(depth[k-width]+depth[k+width]-2*depth[k]);
                float change = Math.max(dx, dy);
                ink = change > 1.3f ? 0xff2abb86 : change > .55f ? 0xff167754 : 0xf5081b15;
            }
            pixels[u[view]+x + (v[view]+y)*WIDTH] = ink;
        }
    }

    private static int triangle(float[] p, int a, int b, int c, int width, float[] depth, int[] winding) {
        float ax=p[a], ay=p[a+1], bx=p[b], by=p[b+1], cx=p[c], cy=p[c+1];
        float denom = (bx-ax)*(cy-ay) - (by-ay)*(cx-ax);
        if (Math.abs(denom) < 1e-5f) return 0;
        int x0=(int)Math.min(ax, Math.min(bx,cx)), x1=(int)Math.max(ax, Math.max(bx,cx));
        int y0=(int)Math.min(ay, Math.min(by,cy)), y1=(int)Math.max(ay, Math.max(by,cy));
        float inv = 1f/denom;
        // Half-open edges count a ray through a shared triangle seam only once.
        boolean edgeS = (cy<ay || (cy==ay && cx<ax)) == (denom>0);
        boolean edgeT = (ay<by || (ay==by && ax<bx)) == (denom>0);
        boolean edgeR = (by<cy || (by==cy && bx<cx)) == (denom>0);
        for (int y=y0; y<=y1; y++) for (int x=x0; x<=x1; x++) {
            float rx=x+.5f-ax, ry=y+.5f-ay;
            float s=(rx*(cy-ay)-ry*(cx-ax))*inv, t=(ry*(bx-ax)-rx*(by-ay))*inv;
            if (s < -1e-6f || t < -1e-6f || s+t > 1.000001f) continue;
            float d=p[a+2]+s*(p[b+2]-p[a+2])+t*(p[c+2]-p[a+2]);
            int k=x+y*width;
            if (d > depth[k]) depth[k] = d;
            if (winding != null && d >= 0 && (s>1e-6f || edgeS)
                    && (t>1e-6f || edgeT) && (s+t<.999999f || edgeR)) {
                winding[k] += denom > 0 ? 1 : -1;
            }
        }
        return (x1-x0+1)*(y1-y0+1);
    }
}
