package com.yourname.radaraddon.radar;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.RadarBand;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 馈源 GHz / HPBW 示意几何。非 tick / 非 EventBus，禁止内部类。
 * 世界锥半角 = HPBW/2；锅张角半角 = requiredIllum/2。
 */
public final class RadarFeedFx {

    public static final double PREVIEW_NEAR = 48.0;
    public static final double RADIATE_NEAR = 64.0;
    public static final double AUDIO_NEAR = 24.0;
    public static final double CONE_LEN = 24.0;
    public static final int MAX_CONES = 4;
    public static final int SEGMENTS = 12;

    private RadarFeedFx() {}

    public static int bandArgb(RadarBand band) {
        int c = band != null ? band.color : 0x3CFF6A;
        return 0xFF000000 | (c & 0x00FFFFFF);
    }

    public static void bandRgb(RadarBand band, float[] out) {
        int c = band != null ? band.color : 0x3CFF6A;
        out[0] = ((c >> 16) & 0xFF) / 255f;
        out[1] = ((c >> 8) & 0xFF) / 255f;
        out[2] = (c & 0xFF) / 255f;
    }

    /** 喇叭半功率全宽 → 锥半角。 */
    public static float hpbwHalf(float hpbw) {
        return Mth.clamp(hpbw * 0.5f, 6f, 80f);
    }

    public static float dishHalf(double requiredIllumDeg) {
        return (float) Mth.clamp(requiredIllumDeg * 0.5, 4.0, 75.0);
    }

    /** 视觉脉冲周期（tick），跟 PRF 档而不是真 PRF。 */
    public static int pulsePeriodTicks(RadarBand band) {
        if (band == RadarBand.L) return 40;
        if (band == RadarBand.S) return 24;
        if (band == RadarBand.C) return 16;
        if (band == RadarBand.KU) return 6;
        return 10;
    }

    public static float pulsePhase(long gameTime, RadarBand band) {
        int p = Math.max(4, pulsePeriodTicks(band));
        return (float) ((gameTime % p) / (double) p);
    }

    public static Vec3 coneDir(Vec3 boresight, float halfDeg, double azDeg) {
        Vec3 f = boresight == null ? new Vec3(0, 1, 0) : boresight;
        if (f.lengthSqr() < 1e-12) f = new Vec3(0, 1, 0);
        else f = f.normalize();
        Vec3 ref = Math.abs(f.y) > 0.92 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = f.cross(ref);
        if (right.lengthSqr() < 1e-10) {
            right = f.cross(new Vec3(0, 0, 1));
        }
        right = right.normalize();
        Vec3 up = right.cross(f).normalize();
        double hr = Math.toRadians(Mth.clamp(halfDeg, 1f, 85f));
        double ar = Math.toRadians(azDeg);
        double sh = Math.sin(hr);
        return f.scale(Math.cos(hr))
                .add(right.scale(sh * Math.cos(ar)))
                .add(up.scale(sh * Math.sin(ar)))
                .normalize();
    }

    public static void line(BufferBuilder buf, Matrix4f mat, Vec3 a, Vec3 b,
                            float r, float g, float bl, float alpha) {
        if (buf == null || mat == null || a == null || b == null) return;
        buf.vertex(mat, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, alpha).endVertex();
        buf.vertex(mat, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, alpha).endVertex();
    }

    public static void drawCone(BufferBuilder buf, Matrix4f mat, Vec3 origin, Vec3 boresight,
                                float halfDeg, double length, int segs,
                                float r, float g, float bl, float alpha, boolean dashed) {
        if (origin == null || boresight == null || length < 1.0) return;
        int n = Mth.clamp(segs, 6, 16);
        Vec3 mid = origin.add(boresight.normalize().scale(length * 0.62));
        line(buf, mat, origin, mid, r, g, bl, alpha * 0.55f);
        Vec3 prev = null;
        Vec3 first = null;
        for (int i = 0; i <= n; i++) {
            double az = 360.0 * i / n;
            if (dashed && (i & 1) == 1) {
                prev = origin.add(coneDir(boresight, halfDeg, az).scale(length));
                continue;
            }
            Vec3 tip = origin.add(coneDir(boresight, halfDeg, az).scale(length));
            if (i % 3 == 0) {
                line(buf, mat, origin, tip, r, g, bl, alpha);
            }
            if (prev != null) {
                line(buf, mat, prev, tip, r, g, bl, alpha * 0.85f);
            }
            if (first == null) first = tip;
            prev = tip;
        }
        if (first != null && prev != null && !dashed) {
            line(buf, mat, prev, first, r, g, bl, alpha * 0.7f);
        }
    }

    public static void drawPulseRing(BufferBuilder buf, Matrix4f mat, Vec3 origin, Vec3 boresight,
                                     float halfDeg, double length, float phase,
                                     int segs, float r, float g, float bl, float alpha) {
        if (origin == null || boresight == null) return;
        double d = length * Mth.clamp(phase, 0.08f, 0.96f);
        int n = Mth.clamp(segs, 6, 16);
        Vec3 prev = null;
        Vec3 first = null;
        for (int i = 0; i <= n; i++) {
            Vec3 p = origin.add(coneDir(boresight, halfDeg, 360.0 * i / n).scale(d));
            if (prev != null) line(buf, mat, prev, p, r, g, bl, alpha);
            if (first == null) first = p;
            prev = p;
        }
        if (first != null && prev != null) line(buf, mat, prev, first, r, g, bl, alpha);
    }

    /** 馈源 GUI 极坐标方向图：扇形 = HPBW，虚线弧 = 锅张角。 */
    public static void drawPolar(GuiGraphics gfx, int cx, int cy, int rad,
                                 float hpbw, double requiredDeg, boolean spill, int bandArgb) {
        if (gfx == null || rad < 12) return;
        int ring = 0x5530A050;
        for (int pct : new int[]{50, 100}) {
            int rr = Math.max(4, rad * pct / 100);
            circle(gfx, cx, cy, rr, ring);
        }
        gfx.fill(cx, cy - rad, cx + 1, cy + rad, 0x4430A050);
        gfx.fill(cx - rad, cy, cx + rad, cy + 1, 0x4430A050);

        int fill = (0x33 << 24) | (bandArgb & 0x00FFFFFF);
        int edge = bandArgb;
        float half = hpbwHalf(hpbw);
        for (float a = -half; a <= half; a += 1.6f) {
            double radA = Math.toRadians(a - 90.0);
            int ex = cx + (int) (rad * Math.cos(radA));
            int ey = cy + (int) (rad * Math.sin(radA));
            guiLine(gfx, cx, cy, ex, ey, fill);
        }
        spoke(gfx, cx, cy, rad, -half - 90f, edge);
        spoke(gfx, cx, cy, rad, half - 90f, edge);
        spoke(gfx, cx, cy, rad, -90f, edge);

        float dish = dishHalf(requiredDeg);
        int dishCol = spill ? 0xAAFF6040 : 0xAAE8A830;
        dashedArc(gfx, cx, cy, rad - 2, -dish - 90f, dish - 90f, dishCol);
        if (spill) {
            dashedArc(gfx, cx, cy, rad + 3, -half - 90f, half - 90f, 0x88FF6040);
        }
        gfx.fill(cx - 1, cy - 1, cx + 2, cy + 2, edge);
    }

    private static void spoke(GuiGraphics g, int cx, int cy, int rad, float deg, int col) {
        double r = Math.toRadians(deg);
        guiLine(g, cx, cy, cx + (int) (rad * Math.cos(r)), cy + (int) (rad * Math.sin(r)), col);
    }

    private static void dashedArc(GuiGraphics g, int cx, int cy, int rad, float from, float to, int col) {
        Vec3 prev = null;
        int i = 0;
        for (float a = from; a <= to + 0.01f; a += 4f) {
            double r = Math.toRadians(a);
            Vec3 p = new Vec3(cx + rad * Math.cos(r), cy + rad * Math.sin(r), 0);
            if (prev != null && (i & 1) == 0) {
                guiLine(g, (int) prev.x, (int) prev.y, (int) p.x, (int) p.y, col);
            }
            prev = p;
            i++;
        }
    }

    private static void circle(GuiGraphics g, int cx, int cy, int rad, int col) {
        int steps = Math.max(16, rad);
        int px = cx + rad;
        int py = cy;
        for (int i = 1; i <= steps; i++) {
            double a = Math.PI * 2.0 * i / steps;
            int x = cx + (int) Math.round(rad * Math.cos(a));
            int y = cy + (int) Math.round(rad * Math.sin(a));
            guiLine(g, px, py, x, y, col);
            px = x;
            py = y;
        }
    }

    private static void guiLine(GuiGraphics g, int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0;
        int y = y0;
        int n = 0;
        while (n++ < 512) {
            g.fill(x, y, x + 1, y + 1, argb);
            if (x == x1 && y == y1) break;
            int e2 = err * 2;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
        }
    }
}
