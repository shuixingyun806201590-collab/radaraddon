package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.List;

public final class GuiShaderSafeMesh {
    public record Rect(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
                       float r, float g, float b, float a) {}
    public static final List<Rect> RECTS = new ArrayList<>();
    public static int bufferLookups;
    private static final VertexConsumer OUT = new VertexConsumer() {};
    private GuiShaderSafeMesh() {}
    public static VertexConsumer quads(GuiGraphics g) { bufferLookups++; return OUT; }
    public static void quad(VertexConsumer vc, Matrix4f mat,
                            float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
                            float r, float g, float b, float a) {
        if (vc != OUT || mat == null) throw new AssertionError("unexpected GUI buffer or pose");
        RECTS.add(new Rect(x0, y0, x1, y1, x2, y2, x3, y3, r, g, b, a));
    }
}
