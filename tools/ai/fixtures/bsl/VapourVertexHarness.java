package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class VapourVertexHarness {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void run(boolean pack) {
        BufferBuilder builder = new BufferBuilder(128);
        VertexFormat format = SonicVapourMaterial.format(pack);
        require(format == (pack ? DefaultVertexFormat.NEW_ENTITY : DefaultVertexFormat.POSITION_TEX_COLOR), "material format");
        builder.begin(VertexFormat.Mode.QUADS, format);
        float[] alphas = {0, 0.035f, 0.12f, 0.3f};
        for (float alpha : alphas) {
            SonicVapourMaterial.vertex(builder, new Matrix4f(), new Matrix3f(), pack, 0x00C00070,
                    9f, 4f, -6f, 2.75f, -0.375f, alpha, 0f, 1f, 0f);
        }
        BufferBuilder.RenderedBuffer finished = builder.end();
        try {
            ByteBuffer data = finished.vertexBuffer().order(ByteOrder.nativeOrder());
            int stride = format.getVertexSize();
            require(stride == (pack ? 36 : 24), "position-texture-color or entity stride");
            require(data.remaining() == stride * alphas.length, "vertex count");
            for (int i = 0; i < alphas.length; i++) {
                int base = i * stride;
                int rgb = base + (pack ? 12 : 20);
                int uv = base + (pack ? 16 : 12);
                require(data.getFloat(base) == 9 && data.getFloat(base+4) == 4 && data.getFloat(base+8) == -6, "position");
                require(data.getFloat(uv) == 2.75f && data.getFloat(uv+4) == -0.375f, "unclamped texture coordinates");
                require(Byte.toUnsignedInt(data.get(rgb)) == (int)(255f * .97f), "red");
                require(Byte.toUnsignedInt(data.get(rgb+1)) == (int)(255f * .98f), "green");
                require(Byte.toUnsignedInt(data.get(rgb+2)) == 255, "blue");
                require(Byte.toUnsignedInt(data.get(rgb+3)) == (int)(255f * alphas[i]), "shell fade below 0.1");
                if (pack) {
                    require(data.getShort(base+24) == (OverlayTexture.NO_OVERLAY & 65535)
                            && data.getShort(base+26) == (OverlayTexture.NO_OVERLAY >>> 16), "unflashed overlay");
                    require(data.getShort(base+28) == 0x70 && data.getShort(base+30) == 0xC0, "world light");
                    require(data.get(base+32) == 0 && data.get(base+33) == 127 && data.get(base+34) == 0, "normal");
                }
            }
        } finally {
            finished.release();
        }
    }

    public static void main(String[] args) {
        run(false);
        run(true);
        System.out.println("PASS real Minecraft BufferBuilder: both materials retain UV, fades, tint, light and normal");
    }
}
