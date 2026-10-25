/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  org.joml.Matrix4f
 */
package com.verr1.controlcraft.content.links.computer.lua.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

final class RenderShapeEmitter {
    private RenderShapeEmitter() {
    }

    static int alpha(int rgba) {
        return rgba >> 24 & 0xFF;
    }

    static int red(int rgba) {
        return rgba >> 16 & 0xFF;
    }

    static int green(int rgba) {
        return rgba >> 8 & 0xFF;
    }

    static int blue(int rgba) {
        return rgba & 0xFF;
    }

    static void emitAxisAlignedQuad(VertexConsumer vertexConsumer, Matrix4f matrix4f, float x0, float y0, float x1, float y1, int rgba) {
        RenderShapeEmitter.emitQuad(vertexConsumer, matrix4f, x0, y0, x0, y1, x1, y1, x1, y0, rgba);
    }

    static void emitQuad(VertexConsumer vertexConsumer, Matrix4f matrix4f, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int rgba) {
        int a = RenderShapeEmitter.alpha(rgba);
        int r = RenderShapeEmitter.red(rgba);
        int g = RenderShapeEmitter.green(rgba);
        int b = RenderShapeEmitter.blue(rgba);
        vertexConsumer.m_252986_(matrix4f, x0, y0, 0.0f).m_6122_(r, g, b, a).m_5752_();
        vertexConsumer.m_252986_(matrix4f, x1, y1, 0.0f).m_6122_(r, g, b, a).m_5752_();
        vertexConsumer.m_252986_(matrix4f, x2, y2, 0.0f).m_6122_(r, g, b, a).m_5752_();
        vertexConsumer.m_252986_(matrix4f, x3, y3, 0.0f).m_6122_(r, g, b, a).m_5752_();
    }

    static void emitTriangle(VertexConsumer vertexConsumer, Matrix4f matrix4f, float x0, float y0, float x1, float y1, float x2, float y2, int rgba) {
        RenderShapeEmitter.emitQuad(vertexConsumer, matrix4f, x0, y0, x1, y1, x2, y2, x0, y0, rgba);
    }
}

