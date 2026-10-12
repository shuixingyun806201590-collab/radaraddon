package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * 光电 HUD / 光束 / FLIR 自有 mesh，禁止碰全局 Tesselator（与蘑菇云 FAR_MESH 同类风险）。
 */
public final class EoRenderMesh {

    private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("eo", 65536);

    private EoRenderMesh() {}

    public static BufferBuilder begin(VertexFormat.Mode mode, VertexFormat format) {
        return MESH.begin(mode, format);
    }

    public static void draw() {
        MESH.drawIfBuilding();
    }

    public static void discardIfBuilding() {
        MESH.discardQuiet();
    }
}
