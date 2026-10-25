/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.RenderType
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Matrix4f
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.data.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.verr1.controlcraft.foundation.data.render.RenderableOutline;
import com.verr1.controlcraft.utils.BezierCurve;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class BezierCurveEntry
implements RenderableOutline {
    private final Vector3dc start;
    private final Vector3dc end;
    private final Vector3dc startDirection;
    private final Vector3dc endDirection;
    private final int segments;
    private final float width;
    private final List<Vector3d> points;
    List<Vector3dc> tangents = new ArrayList<Vector3dc>();
    List<Vector3dc> normals = new ArrayList<Vector3dc>();
    List<Vector3dc> binormals = new ArrayList<Vector3dc>();
    List<Vector3dc[]> squareVertices = new ArrayList<Vector3dc[]>();

    public BezierCurveEntry(Vector3dc start, Vector3dc end, Vector3dc startDirection, Vector3dc endDirection, float width, int segments) {
        this.start = start;
        this.end = end;
        this.startDirection = startDirection;
        this.endDirection = endDirection;
        this.segments = segments;
        this.width = width;
        this.points = BezierCurve.calculateCubicBezier(start, (Vector3dc)start.add(startDirection, new Vector3d()), (Vector3dc)end.add(endDirection, new Vector3d()), end, segments);
        this.createVertices();
    }

    @Override
    public void tick() {
    }

    private void createVertices() {
        Vector3d binormal;
        Vector3d normal;
        if (this.points.size() < 2) {
            return;
        }
        for (int i = 0; i < this.points.size(); ++i) {
            Vector3d tangent = i == 0 ? this.points.get(1).sub((Vector3dc)this.points.get(0), new Vector3d()).normalize() : (i == this.points.size() - 1 ? this.points.get(i).sub((Vector3dc)this.points.get(i - 1), new Vector3d()).normalize() : this.points.get(i + 1).sub((Vector3dc)this.points.get(i - 1), new Vector3d()).normalize());
            this.tangents.add((Vector3dc)tangent);
        }
        Vector3d up = new Vector3d(0.0, 1.0, 0.0);
        for (Vector3dc tangent : this.tangents) {
            normal = tangent.cross((Vector3dc)up, new Vector3d()).normalize();
            if (normal.lengthSquared() < 0.01 && (normal = tangent.cross((Vector3dc)new Vector3d(1.0, 0.0, 0.0), new Vector3d()).normalize()).lengthSquared() < 0.01) {
                normal = tangent.cross((Vector3dc)new Vector3d(0.0, 0.0, 1.0), new Vector3d()).normalize();
            }
            binormal = tangent.cross((Vector3dc)normal, new Vector3d()).normalize();
            this.normals.add((Vector3dc)normal);
            this.binormals.add((Vector3dc)binormal);
        }
        for (int i = 0; i < this.points.size(); ++i) {
            Vector3dc point = (Vector3dc)this.points.get(i);
            normal = this.normals.get(i);
            binormal = this.binormals.get(i);
            float halfWidth = this.width / 2.0f;
            Vector3d[] vertices = new Vector3d[]{point.add((Vector3dc)normal.mul((double)halfWidth, new Vector3d()), new Vector3d()).add((Vector3dc)binormal.mul((double)halfWidth, new Vector3d())), point.add((Vector3dc)normal.mul((double)halfWidth, new Vector3d()), new Vector3d()).add((Vector3dc)binormal.mul((double)(-halfWidth), new Vector3d())), point.add((Vector3dc)normal.mul((double)(-halfWidth), new Vector3d()), new Vector3d()).add((Vector3dc)binormal.mul((double)(-halfWidth), new Vector3d())), point.add((Vector3dc)normal.mul((double)(-halfWidth), new Vector3d()), new Vector3d()).add((Vector3dc)binormal.mul((double)halfWidth, new Vector3d()))};
            this.squareVertices.add((Vector3dc[])vertices);
        }
    }

    @Override
    public void render(PoseStack ms, MultiBufferSource buffer, Vec3 camera, float pt) {
        ms.m_85836_();
        ms.m_85837_(-camera.f_82479_, -camera.f_82480_, -camera.f_82481_);
        this.renderInto(buffer.m_6299_(RenderType.m_269313_()), ms.m_85850_().m_252922_(), -16711681);
        ms.m_85849_();
    }

    public void renderInto(VertexConsumer consumer, Matrix4f matrix, int color) {
        float r = (float)(color >> 16 & 0xFF) / 255.0f;
        float g = (float)(color >> 8 & 0xFF) / 255.0f;
        float b = (float)(color & 0xFF) / 255.0f;
        for (int i = 0; i < this.points.size() - 1; ++i) {
            Vector3dc[] curr = this.squareVertices.get(i);
            Vector3dc[] next = this.squareVertices.get(i + 1);
            BezierCurveEntry.addVertex(consumer, matrix, curr[0], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[1], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[0], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[1], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[1], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[0], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[2], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[3], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[2], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[3], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[3], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[2], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[3], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[0], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[3], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[0], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[0], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[3], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[1], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[2], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[1], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, curr[2], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[2], r, g, b);
            BezierCurveEntry.addVertex(consumer, matrix, next[1], r, g, b);
        }
    }

    private static void addVertex(VertexConsumer consumer, Matrix4f matrix, Vector3dc pos, float r, float g, float b) {
        consumer.m_252986_(matrix, (float)pos.x(), (float)pos.y(), (float)pos.z()).m_85950_(r, g, b, 1.0f).m_5752_();
    }
}

