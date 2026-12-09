package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.function.BooleanSupplier;

/** Worker-only assembly. No live level, chunk manager, block model or GL reads. */
final class DhGroundObjectMeshBuild implements DhGroundObjectFaceSink {
    static final int PART_VERTICES = 32766, MAX_VERTICES = 262140;
    private static final ArrayBlockingQueue<BufferBuilder> FREE = new ArrayBlockingQueue<>(18);
    private final List<DhGroundObjectBufferPart> parts = new ArrayList<>();
    private final BufferBuilder[] current = new BufferBuilder[2];
    private final int[] counts = new int[2];
    private final float[] vertices = new float[12];
    private int total;

    static DhGroundObjectBuilt build(long generation, long group, long version, DhGroundObjectChunk[] chunks,
            BooleanSupplier cancelled) {
        DhGroundObjectMeshBuild build = new DhGroundObjectMeshBuild();
        boolean success = false;
        try {
            DhGroundObjectGeometry.build(chunks, cancelled, build);
            build.finish(0);
            build.finish(1);
            long[] members = java.util.Arrays.stream(chunks).filter(java.util.Objects::nonNull)
                    .mapToLong(DhGroundObjectChunk::key).toArray();
            DhGroundObjectBuilt result = new DhGroundObjectBuilt(generation, group, version, members, build.parts);
            success = true;
            return result;
        } finally {
            if (!success) {
                // An interrupted build owns its builders outright; no GL upload has seen them.
                for (int lane = 0; lane < 2; lane++) if (build.current[lane] != null) {
                    BufferBuilder bb = build.current[lane];
                    build.current[lane] = null;
                    bb.end().release();
                    recycle(bb);
                }
                for (DhGroundObjectBufferPart part : build.parts) part.release();
            }
        }
    }

    static void recycle(BufferBuilder builder) { FREE.offer(builder); }

    private void finish(int lane) {
        BufferBuilder bb = current[lane];
        if (bb == null) return;
        current[lane] = null;
        BufferBuilder.RenderedBuffer rendered = bb.end();
        parts.add(new DhGroundObjectBufferPart(bb, rendered, lane == 1));
        counts[lane] = 0;
    }

    @Override
    public void quad(int axis, int plane, int u0, int v0, int u1, int v1, int rgb, int kind) {
        if (total + 6 > MAX_VERTICES) throw new IllegalArgumentException("Object vertex budget");
        int lane = kind == DhGroundObjectChunk.WATER ? 1 : 0;
        if (counts[lane] + 6 > PART_VERTICES) finish(lane);
        BufferBuilder bb = current[lane];
        if (bb == null) {
            bb = FREE.poll();
            if (bb == null) bb = new BufferBuilder(65536);
            bb.begin(VertexFormat.Mode.TRIANGLES, DhGroundMeshShader.FORMAT);
            current[lane] = bb;
        }
        switch (axis) {
            case 0 -> corners(plane,v0,u0, plane,v0,u1, plane,v1,u1, plane,v1,u0);
            case 1 -> corners(plane,v0,u0, plane,v1,u0, plane,v1,u1, plane,v0,u1);
            case 2 -> corners(u0,plane,v0, u1,plane,v0, u1,plane,v1, u0,plane,v1);
            case 3 -> corners(u0,plane,v0, u0,plane,v1, u1,plane,v1, u1,plane,v0);
            case 4 -> corners(u0,v0,plane, u0,v1,plane, u1,v1,plane, u1,v0,plane);
            case 5 -> corners(u0,v0,plane, u1,v0,plane, u1,v1,plane, u0,v1,plane);
            default -> throw new IllegalArgumentException("Object face axis");
        }
        float nx = axis < 2 ? (axis == 0 ? -1 : 1) : 0;
        float ny = axis >= 2 && axis < 4 ? (axis == 2 ? -1 : 1) : 0;
        float nz = axis >= 4 ? (axis == 4 ? -1 : 1) : 0;
        vertex(bb,0,rgb,kind,nx,ny,nz); vertex(bb,1,rgb,kind,nx,ny,nz); vertex(bb,2,rgb,kind,nx,ny,nz);
        vertex(bb,0,rgb,kind,nx,ny,nz); vertex(bb,2,rgb,kind,nx,ny,nz); vertex(bb,3,rgb,kind,nx,ny,nz);
        total += 6;
        counts[lane] += 6;
    }

    private void corners(float x0,float y0,float z0,float x1,float y1,float z1,
            float x2,float y2,float z2,float x3,float y3,float z3) {
        vertices[0]=x0; vertices[1]=y0; vertices[2]=z0;
        vertices[3]=x1; vertices[4]=y1; vertices[5]=z1;
        vertices[6]=x2; vertices[7]=y2; vertices[8]=z2;
        vertices[9]=x3; vertices[10]=y3; vertices[11]=z3;
    }

    private void vertex(BufferBuilder bb, int corner, int rgb, int kind, float nx, float ny, float nz) {
        int i = corner * 3;
        bb.vertex(vertices[i], vertices[i + 1], vertices[i + 2])
                .uv(kind == DhGroundObjectChunk.LAVA ? 1f : 0f, 0f)
                .color((rgb >>> 16) & 255, (rgb >>> 8) & 255, rgb & 255, kind == DhGroundObjectChunk.WATER ? 64 : 255)
                .normal(nx, ny, nz).uv2(0, -1).endVertex();
    }
}
