package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Self-lit marks and screens under BSL. The pack's response is rebuilt here from constants the test script
 * read out of the installed pack (args: program gain, exposure, white curve, white path), not from
 * PackEmissive, so a wrong inversion in production code shows up as a display error.
 */
public final class EmissiveHarness {
    private static double gain, exposure, whiteCurve, whitePath;

    private static void verify(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    /** gbuffers_spidereyes / gbuffers_beaconbeam, then composite5 BSLTonemap and the display encode. */
    private static double[] shown(double r, double g, double b) {
        double[] c = {gain * Math.pow(r, 2.2) * exposure, gain * Math.pow(g, 2.2) * exposure, gain * Math.pow(b, 2.2) * exposure};
        double a = 0.03 * whitePath, bb = 0.01 * whitePath, cc = 1 - (a + bb), d = 1 - (a + a);
        double[][] desat = {{cc, a, bb}, {a, d, a}, {bb, a, cc}};
        double[] m = mul(c, desat);
        for (int i = 0; i < 3; i++) m[i] = m[i] / Math.pow(Math.pow(m[i], whiteCurve) + 1.0, 1.0 / whiteCurve);
        double[] out = mul(m, invert(desat));
        for (int i = 0; i < 3; i++) out[i] = Math.pow(Math.max(0, Math.min(1, out[i])), 1.0 / 2.2);
        return out;
    }

    /** GLSL "vector * matrix" with the constructor's column vectors, as in BSLTonemap. */
    private static double[] mul(double[] v, double[][] columns) {
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) out[i] = v[0] * columns[i][0] + v[1] * columns[i][1] + v[2] * columns[i][2];
        return out;
    }

    private static double[][] invert(double[][] m) {
        double det = m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
                + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
        double[][] o = new double[3][3];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
            int a = (j + 1) % 3, b = (j + 2) % 3, c = (i + 1) % 3, d = (i + 2) % 3;
            o[i][j] = (m[a][c] * m[b][d] - m[a][d] * m[b][c]) / det;
        }
        return o;
    }

    private static double grey(double sent) {
        return shown(sent, sent, sent)[0];
    }

    private static void colourModel() {
        // The reason for all of this: untouched colours saturate in the pack's emissive programs.
        verify(grey(0.25) > 0.75 && grey(0.5) > 0.95, "pack no longer saturates emissive colours: " + grey(0.25));
        double worst = 0, worstTint = 0, last = -1;
        for (int i = 0; i < 256; i++) {
            double wanted = i / 255.0, got = grey(PackEmissive.mark(i) / 255.0);
            verify(got >= last - 1e-9, "mark response must be monotone at " + i);
            last = got;
            worst = Math.max(worst, Math.abs(got - wanted));
            worstTint = Math.max(worstTint, Math.abs(grey(PackEmissive.tint(i) / 255.0) - wanted));
        }
        verify(worst < 0.05, "marks drift from the authored colour by " + worst);
        verify(worstTint < 0.10, "tinted screens drift from the authored colour by " + worstTint);
        // Saturated hues keep their hue: the dominant channel stays dominant, the others stay dark.
        int[][] hues = {{255, 40, 40}, {40, 255, 80}, {60, 140, 255}, {255, 176, 0}, {0, 255, 255}};
        double worstHue = 0, worstBleed = 0;
        for (int[] h : hues) {
            double[] got = shown(PackEmissive.mark(h[0]) / 255.0, PackEmissive.mark(h[1]) / 255.0, PackEmissive.mark(h[2]) / 255.0);
            double[] raw = shown(h[0] / 255.0, h[1] / 255.0, h[2] / 255.0);
            for (int i = 0; i < 3; i++) {
                double wanted = h[i] / 255.0;
                if (wanted > 0.5) worstHue = Math.max(worstHue, Math.abs(got[i] - wanted));
                else {
                    // The pack's white path lifts dark channels beside very bright ones; it must stay well
                    // below the bright channels and far below what the unprepared colour gives.
                    worstBleed = Math.max(worstBleed, got[i] - wanted);
                    verify(got[i] < raw[i] - 0.15 || raw[i] < 0.3, "prepared hue no purer than raw: " + got[i] + " vs " + raw[i]);
                }
            }
        }
        verify(worstHue < 0.06, "bright channel drift " + worstHue);
        verify(worstBleed < 0.36, "dark channel lifted by " + worstBleed);
        verify(PackEmissive.beaconAlpha(0) == 0 && PackEmissive.beaconAlpha(255) == 255, "alpha ends");
        double lastAlpha = 0;
        for (int a = 1; a < 256; a++) {
            double back = Math.sqrt(PackEmissive.beaconAlpha(a) / 255.0);
            verify(back >= lastAlpha, "beacon alpha must be monotone at " + a);
            lastAlpha = back;
            // Eight bits of squared alpha cannot go below sqrt(1/255) = 6%: faint washes come out a little denser.
            verify(Math.abs(back - a / 255.0) < (a < 32 ? 0.06 : 0.02), "beacon alpha " + a + " comes back as " + back);
        }
        verify(PackEmissive.supports("BSL_v8.4.zip") && PackEmissive.supports("bsl v8.4") && !PackEmissive.supports(null)
                && !PackEmissive.supports("ComplementaryReimagined_r5.zip"), "pack match");
        System.out.println("PASS colour model: marks within " + String.format("%.3f", worst) + ", tinted screens within "
                + String.format("%.3f", worstTint) + " of the authored colour; bright channels of saturated hues within "
                + String.format("%.3f", worstHue) + ", dark channels lifted by at most " + String.format("%.3f", worstBleed));
    }

    private static int[] markBytes(boolean glow, boolean pack, boolean emissive, boolean texture) {
        ShaderPipelineCompat.active = pack;
        ShaderPipelineCompat.emissive = emissive;
        WorldColorBuffer builder = new WorldColorBuffer(128, glow);
        var input = texture ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR;
        builder.beginMaterial(VertexFormat.Mode.QUADS, input, texture);
        for (int i = 0; i < 4; i++) {
            var v = builder.vertex(i, 0, 0);
            if (texture) v.uv(.25f, .75f);
            v.color(128, 255, 32, 9).endVertex();
        }
        var batch = builder.end();
        try {
            verify(batch.drawState().format() == (pack ? DefaultVertexFormat.NEW_ENTITY : input), "format");
            ByteBuffer bytes = batch.vertexBuffer().order(ByteOrder.nativeOrder());
            int at = texture && !pack ? 20 : 12;
            return new int[]{Byte.toUnsignedInt(bytes.get(at)), Byte.toUnsignedInt(bytes.get(at + 1)),
                    Byte.toUnsignedInt(bytes.get(at + 2)), Byte.toUnsignedInt(bytes.get(at + 3))};
        } finally {
            batch.release();
        }
    }

    private static void same(int[] got, int r, int g, int b, int a, String what) {
        verify(got[0] == r && got[1] == g && got[2] == b && got[3] == a, what + ": " + java.util.Arrays.toString(got));
    }

    private static void marks() {
        int[] lit = markBytes(true, true, true, false);
        same(lit, PackEmissive.mark(128), PackEmissive.mark(255), PackEmissive.mark(32), 9, "self-lit mark under BSL");
        verify(lit[0] < 128 && lit[1] < 255, "prepared colours must be darker than authored");
        same(markBytes(true, true, false, false), 128, 255, 32, 9, "self-lit mark under another pack stays as authored");
        same(markBytes(false, true, true, false), 128, 255, 32, 9, "lit matter (dust, smoke) is not prepared");
        same(markBytes(true, true, true, true), 128, 255, 32, 9, "textured batches stay on the lit route");
        same(markBytes(true, false, false, false), 128, 255, 32, 9, "no pack: bytes as authored");
        same(markBytes(true, false, true, false), 128, 255, 32, 9, "no pack wins over a stale pack name");
        System.out.println("PASS world marks: prepared only for self-lit, untextured batches under BSL; soft alpha 9/255 kept");
    }

    private static RenderType requested;

    private static void screens() {
        ResourceLocation texture = new ResourceLocation("radaraddon", "test_screen");
        BufferBuilder block = new BufferBuilder(256);
        MultiBufferSource source = type -> { requested = type; return block; };

        ShaderPipelineCompat.active = false;
        ShaderPipelineCompat.emissive = false;
        ShaderPipelineCompat.shadow = false;
        verify(ScreenGlow.buffer(source, texture, false) == block && requested == RenderType.text(texture), "no pack: vanilla text");
        verify(ScreenGlow.buffer(source, texture, true) == block && requested == RenderType.textSeeThrough(texture),
                "no pack: vanilla see-through text");
        ShaderPipelineCompat.active = true;
        verify(ScreenGlow.buffer(source, texture, false) == block && requested == RenderType.text(texture), "other pack: vanilla text");
        ShaderPipelineCompat.emissive = true;
        ShaderPipelineCompat.shadow = true;
        verify(ScreenGlow.buffer(source, texture, false) == block && requested == RenderType.text(texture), "shadow pass: vanilla text");
        ShaderPipelineCompat.shadow = false;

        VertexConsumer through = ScreenGlow.buffer(source, texture, true);
        RenderType seeThrough = requested;
        block.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        VertexConsumer out = ScreenGlow.buffer(source, texture, false);
        verify(out != block && through != block, "BSL: wrapped consumer");
        verify(requested != seeThrough && requested == ScreenGlowRenderType.get(texture, false)
                && seeThrough == ScreenGlowRenderType.get(texture, true), "BSL: cached unlit types, one per depth rule");
        verify(requested.format() == DefaultVertexFormat.BLOCK && requested.mode() == VertexFormat.Mode.QUADS, "beacon layout");
        // The quad exactly as SensorDisplayRenderer / ConsoleCrtRenderer emit it: text layout, no normal.
        int[] argb = {0xFF06140E, 0xAA1A4A32, 0x1006080C, 0xFFFFFFFF};
        for (int i = 0; i < 4; i++) {
            out.vertex(i, 2, 3).color((argb[i] >> 16) & 255, (argb[i] >> 8) & 255, argb[i] & 255, argb[i] >>> 24)
                    .uv(.125f * i, .5f).uv2(0x00F000F0).endVertex();
        }
        var batch = block.end();
        try {
            verify(batch.drawState().vertexCount() == 4, "four vertices");
            ByteBuffer bytes = batch.vertexBuffer().order(ByteOrder.nativeOrder());
            int stride = DefaultVertexFormat.BLOCK.getVertexSize();
            for (int i = 0; i < 4; i++) {
                int base = i * stride;
                verify(bytes.getFloat(base) == i && bytes.getFloat(base + 8) == 3, "position");
                verify(Byte.toUnsignedInt(bytes.get(base + 12)) == PackEmissive.tint((argb[i] >> 16) & 255)
                        && Byte.toUnsignedInt(bytes.get(base + 14)) == PackEmissive.tint(argb[i] & 255), "tinted colour");
                verify(Byte.toUnsignedInt(bytes.get(base + 15)) == PackEmissive.beaconAlpha(argb[i] >>> 24), "squared alpha");
                verify(bytes.getFloat(base + 16) == .125f * i && bytes.getFloat(base + 20) == .5f, "uv");
                verify(bytes.getShort(base + 24) == 0xF0 && bytes.getShort(base + 26) == 0xF0, "light map");
                verify(bytes.get(base + 28) == 0 && bytes.get(base + 29) == 127 && bytes.get(base + 30) == 0, "normal");
            }
            // The 6% panel wash (0x10 alpha) is still there after the pack's sqrt.
            verify(Byte.toUnsignedInt(bytes.get(2 * stride + 15)) >= 1, "faint wash survives");
            verify(Byte.toUnsignedInt(bytes.get(3 * stride + 12)) < 255, "white must be reduced for the pack gain");
        } finally {
            batch.release();
        }
        System.out.println("PASS screens: vanilla text without BSL and in the shadow pass; beacon layout, tint, alpha, light and normal under BSL");
    }

    public static void main(String[] args) {
        gain = Double.parseDouble(args[0]);
        exposure = Double.parseDouble(args[1]);
        whiteCurve = Double.parseDouble(args[2]);
        whitePath = Double.parseDouble(args[3]);
        RenderSystem.initRenderThread();
        colourModel();
        marks();
        // RenderType's static initialiser reaches the block registry.
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        screens();
    }
}
