/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.RenderType
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Position
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Matrix4d
 *  org.joml.Matrix4dc
 *  org.joml.Matrix4f
 *  org.joml.Matrix4fc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.ClientShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.api.ships.properties.ShipTransform
 */
package com.verr1.controlcraft.foundation.data.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.verr1.controlcraft.foundation.data.render.RenderableOutline;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.BezierCurve;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

public class CimulinkWireEntry
implements RenderableOutline {
    private final Vector3dc start;
    private final Vector3dc end;
    private final Vector3d start_wc = new Vector3d();
    private final Vector3d end_wc = new Vector3d();
    private final Vector3dc startDirection;
    private final Vector3dc endDirection;
    private final Vector3d startDirection_wc = new Vector3d();
    private final Vector3d endDirection_wc = new Vector3d();
    private final int segments;
    private final float width;
    private final List<Vector3d> offsets = new ArrayList<Vector3d>();
    private boolean shouldAlwaysRecreate = false;
    private float lightStart = 0.3f;
    private float lightEnd = 0.3f;
    private int flashFrame = -1;
    List<Vector3dc> tangents = new ArrayList<Vector3dc>();
    List<Vector3dc> normals = new ArrayList<Vector3dc>();
    List<Vector3dc> binormals = new ArrayList<Vector3dc>();
    List<Vector3dc[]> squareVertices = new ArrayList<Vector3dc[]>();

    public CimulinkWireEntry(Vector3dc start, Vector3dc end, Vector3dc startDirection, Vector3dc endDirection, float width, int segments) {
        this.start = start;
        this.end = end;
        this.startDirection = startDirection;
        this.endDirection = endDirection;
        this.segments = segments;
        this.width = width;
        this.checkAlways();
        this.recreate();
    }

    private void clearAll() {
        this.offsets.clear();
        this.tangents.clear();
        this.normals.clear();
        this.binormals.clear();
        this.squareVertices.clear();
    }

    public void checkAlways() {
        Ship s0 = ValkyrienSkies.getShipManagingBlock((Level)Minecraft.m_91087_().f_91073_, BlockPos.m_274446_((Position)ValkyrienSkies.toMinecraft(this.start)));
        Ship s1 = ValkyrienSkies.getShipManagingBlock((Level)Minecraft.m_91087_().f_91073_, BlockPos.m_274446_((Position)ValkyrienSkies.toMinecraft(this.end)));
        if (s0 == null || s1 == null) {
            this.shouldAlwaysRecreate = s0 != null || s1 != null;
            return;
        }
        this.shouldAlwaysRecreate = s0.getId() != s1.getId();
    }

    public void calculateWorldCoordinate() {
        if (!this.shouldAlwaysRecreate) {
            this.start_wc.set(this.start);
            this.end_wc.set(this.end);
            this.startDirection_wc.set(this.startDirection);
            this.endDirection_wc.set(this.endDirection);
            return;
        }
        Matrix4dc transform_start = this.transformAt(this.start);
        this.start_wc.set((Vector3dc)transform_start.transformPosition(this.start, new Vector3d()));
        this.startDirection_wc.set((Vector3dc)transform_start.transformDirection(this.startDirection, new Vector3d()));
        Matrix4dc transform_end = this.transformAt(this.end);
        this.end_wc.set((Vector3dc)transform_end.transformPosition(this.end, new Vector3d()));
        this.endDirection_wc.set((Vector3dc)transform_end.transformDirection(this.endDirection, new Vector3d()));
    }

    private void recreate() {
        this.clearAll();
        this.calculateWorldCoordinate();
        this.offsets.addAll(BezierCurve.calculateCubicBezier((Vector3dc)new Vector3d(), (Vector3dc)this.startDirection_wc, (Vector3dc)this.end_wc.sub((Vector3dc)this.start_wc, new Vector3d()).add((Vector3dc)this.endDirection_wc, new Vector3d()), (Vector3dc)this.end_wc.sub((Vector3dc)this.start_wc, new Vector3d()), this.segments));
        this.createVertices();
    }

    public CimulinkWireEntry setLights(float lightStart, float lightEnd) {
        this.lightStart = Math.max(0.0f, Math.min(1.0f, lightStart));
        this.lightEnd = Math.max(0.0f, Math.min(1.0f, lightEnd));
        return this;
    }

    public CimulinkWireEntry flash() {
        if (this.flashFrame != -1) {
            return this;
        }
        this.flashFrame = 0;
        return this;
    }

    @Override
    public void tick() {
        if (this.flashFrame >= 0) {
            ++this.flashFrame;
            if (this.flashFrame >= this.segments) {
                this.flashFrame = -1;
            }
        }
    }

    private void createVertices() {
        Vector3d binormal;
        Vector3d normal;
        if (this.offsets.size() < 2) {
            return;
        }
        for (int i = 0; i < this.offsets.size(); ++i) {
            Vector3d tangent = i == 0 ? this.offsets.get(1).sub((Vector3dc)this.offsets.get(0), new Vector3d()).normalize() : (i == this.offsets.size() - 1 ? this.offsets.get(i).sub((Vector3dc)this.offsets.get(i - 1), new Vector3d()).normalize() : this.offsets.get(i + 1).sub((Vector3dc)this.offsets.get(i - 1), new Vector3d()).normalize());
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
        for (int i = 0; i < this.offsets.size(); ++i) {
            Vector3dc point = (Vector3dc)this.offsets.get(i);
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
        if (this.shouldAlwaysRecreate) {
            this.recreate();
        }
        float[] lightLevels = new float[this.segments];
        for (int i = 0; i < this.segments; ++i) {
            float t = (float)i / (float)(this.segments - 1);
            lightLevels[i] = this.lightStart + (this.lightEnd - this.lightStart) * t;
        }
        Matrix4dc transform = this.transformAt(this.start);
        Matrix4d renderTransform = new Matrix4d((Matrix4fc)ms.m_85850_().m_252922_());
        Matrix4d coupled = new Matrix4d((Matrix4dc)renderTransform).mul(transform, new Matrix4d());
        this.renderIntoTransformed(buffer.m_6299_(RenderType.m_269313_()), (Matrix4dc)(this.shouldAlwaysRecreate ? renderTransform : coupled), (Vector3dc)coupled.transformPosition(this.start, new Vector3d()), -16711681, -65281, lightLevels);
        ms.m_85849_();
    }

    public Matrix4dc transformAt(Vector3dc v) {
        return Optional.ofNullable(ValkyrienSkies.getShipManagingBlock((Level)Minecraft.m_91087_().f_91073_, BlockPos.m_274446_((Position)ValkyrienSkies.toMinecraft(v)))).map(ship -> (ClientShip)ship).map(ClientShip::getRenderTransform).map(ShipTransform::getShipToWorld).orElse((Matrix4dc)new Matrix4d());
    }

    public void renderInto(VertexConsumer consumer, Matrix4f matrix, int color, int flashColor, float[] lightLevels) {
        float r = (float)(color >> 16 & 0xFF) / 255.0f;
        float g = (float)(color >> 8 & 0xFF) / 255.0f;
        float b = (float)(color & 0xFF) / 255.0f;
        float fr = (float)(flashColor >> 16 & 0xFF) / 255.0f;
        float fg = (float)(flashColor >> 8 & 0xFF) / 255.0f;
        float fb = (float)(flashColor & 0xFF) / 255.0f;
        for (int i = 0; i < this.offsets.size() - 1; ++i) {
            Vector3dc[] curr = this.squareVertices.get(i);
            Vector3dc[] next = this.squareVertices.get(i + 1);
            boolean isFlashing = this.flashFrame == i;
            float lr = isFlashing ? fr : r;
            float lg = isFlashing ? fg : g;
            float lb = isFlashing ? fb : b;
            float light = lightLevels[i];
            CimulinkWireEntry.addVertex(consumer, matrix, curr[0], lr *= light, lg *= light, lb *= light);
            CimulinkWireEntry.addVertex(consumer, matrix, next[0], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[1], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[0], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[1], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[1], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[2], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[2], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[3], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[2], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[3], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[3], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[3], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[3], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[0], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[3], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[0], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[0], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[1], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[1], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[2], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[1], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, next[2], lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, matrix, curr[2], lr, lg, lb);
        }
    }

    public void renderIntoTransformed(VertexConsumer consumer, Matrix4dc matrix, Vector3dc transformedStart, int color, int flashColor, float[] lightLevels) {
        float r = (float)(color >> 16 & 0xFF) / 255.0f;
        float g = (float)(color >> 8 & 0xFF) / 255.0f;
        float b = (float)(color & 0xFF) / 255.0f;
        float fr = (float)(flashColor >> 16 & 0xFF) / 255.0f;
        float fg = (float)(flashColor >> 8 & 0xFF) / 255.0f;
        float fb = (float)(flashColor & 0xFF) / 255.0f;
        for (int i = 0; i < this.offsets.size() - 1; ++i) {
            Vector3dc[] curr = this.squareVertices.get(i);
            Vector3dc[] next = this.squareVertices.get(i + 1);
            boolean isFlashing = this.flashFrame == i;
            float lr = isFlashing ? fr : r;
            float lg = isFlashing ? fg : g;
            float lb = isFlashing ? fb : b;
            float light = lightLevels[i];
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[0], new Vector3d()).add(transformedStart, new Vector3d()), lr *= light, lg *= light, lb *= light);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[0], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[1], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[0], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[1], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[1], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[2], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[2], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[3], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[2], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[3], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[3], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[3], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[3], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[0], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[3], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[0], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[0], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[1], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[1], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[2], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[1], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(next[2], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
            CimulinkWireEntry.addVertex(consumer, (Vector3dc)matrix.transformDirection(curr[2], new Vector3d()).add(transformedStart, new Vector3d()), lr, lg, lb);
        }
    }

    private static void addVertex(VertexConsumer consumer, Matrix4f matrix, Vector3dc pos, float r, float g, float b) {
        consumer.m_252986_(matrix, (float)pos.x(), (float)pos.y(), (float)pos.z()).m_85950_(r, g, b, 1.0f).m_5752_();
    }

    private static void addVertex(VertexConsumer consumer, Vector3dc pos, float r, float g, float b) {
        consumer.m_5483_((double)((float)pos.x()), (double)((float)pos.y()), (double)((float)pos.z())).m_85950_(r, g, b, 1.0f).m_5752_();
    }
}

