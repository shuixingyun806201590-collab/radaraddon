package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 墙屏 PPI 共用视效：边框、方位刻度、CRT 线、扫描扇、光晕。
 * 全部是轻量像素操作，避免大半径多层 filledCircle。
 */
public final class PpiFx {

    private PpiFx() {}

    /** 外框井 + 四角高光 */
    public static void drawBezel(PixelCanvas c, int pad, int scope, int accentRgb) {
        drawBezel(c, pad, scope, accentRgb, 0xFF010604, 0xFF06140E, 0xFF0A1C14);
    }

    /** 外框井 + 四角高光（三层井色由调色板给，PL-008 D4） */
    public static void drawBezel(PixelCanvas c, int pad, int scope, int accentRgb, int outer, int mid, int inner) {
        int x0 = pad - 3, y0 = pad - 3, x1 = pad + scope + 3, y1 = pad + scope + 3;
        c.fill(x0, y0, x1, y1, outer);
        c.fill(pad - 2, pad - 2, pad + scope + 2, pad + scope + 2, mid);
        c.fill(pad - 1, pad - 1, pad + scope + 1, pad + scope + 1, inner);
        int a = (0xAA << 24) | (accentRgb & 0x00FFFFFF);
        int len = Math.max(8, scope / 18);
        // 四角 L
        c.fill(x0, y0, x0 + len, y0 + 2, a);
        c.fill(x0, y0, x0 + 2, y0 + len, a);
        c.fill(x1 - len, y0, x1, y0 + 2, a);
        c.fill(x1 - 2, y0, x1, y0 + len, a);
        c.fill(x0, y1 - 2, x0 + len, y1, a);
        c.fill(x0, y1 - len, x0 + 2, y1, a);
        c.fill(x1 - len, y1 - 2, x1, y1, a);
        c.fill(x1 - 2, y1 - len, x1, y1, a);
    }

    /** 盘面：外暗内亮，仅 4 层 */
    public static void drawDisk(PixelCanvas c, int cx, int cy, int R, int edge, int mid, int core) {
        c.filledCircle(cx, cy, R, edge);
        c.filledCircle(cx, cy, Math.max(1, R * 4 / 5), mid);
        c.filledCircle(cx, cy, Math.max(1, R / 2), core);
        c.filledCircle(cx, cy, Math.max(1, R / 5), brighten(core, 12));
    }

    /** 外环双线 + 内圈微光 */
    public static void drawRim(PixelCanvas c, int cx, int cy, int R, int accentRgb) {
        c.circle(cx, cy, R, 0xFF000000 | (accentRgb & 0x00FFFFFF));
        c.circle(cx, cy, R - 1, (0x88 << 24) | (accentRgb & 0x00FFFFFF));
        c.circle(cx, cy, R - 2, (0x33 << 24) | (accentRgb & 0x00FFFFFF));
        // 边缘 vignette：几圈半透明暗环
        for (int i = 0; i < 4; i++) {
            int rr = R - 3 - i * 2;
            if (rr <= 0) break;
            c.circle(cx, cy, rr, 0x18000000);
        }
    }

    /** 方位刻度：主刻 30°，次刻 10°；四主方位叠数字。 */
    public static void drawAzimuthTicks(PixelCanvas c, int cx, int cy, int R, int color) {
        for (int deg = 0; deg < 360; deg += 10) {
            boolean major = deg % 30 == 0;
            double rad = Math.toRadians(deg);
            double cos = Math.cos(rad), sin = Math.sin(rad);
            int outer = R - 1;
            int inner = R - (major ? 8 : 4);
            int x0 = cx + (int) (cos * outer);
            int y0 = cy + (int) (sin * outer);
            int x1 = cx + (int) (cos * inner);
            int y1 = cy + (int) (sin * inner);
            int col = major ? color : ((0x55 << 24) | (color & 0x00FFFFFF));
            c.line(x0, y0, x1, y1, col);
        }
        // 0/90/180/270 数字贴在刻度内侧（数学角：0=东）
        int labelCol = 0xFF000000 | (color & 0x00FFFFFF);
        for (int deg : new int[]{0, 90, 180, 270}) {
            double rad = Math.toRadians(deg);
            int lx = cx + (int) (Math.cos(rad) * (R - 16)) - 6;
            int ly = cy + (int) (Math.sin(rad) * (R - 16)) - 3;
            PpiText.drawTiny(c, String.format("%03d", deg), lx, ly, labelCol);
        }
    }

    /** 虚线距离环 */
    public static void dashedCircle(PixelCanvas c, int cx, int cy, int r, int argb, int dashDeg, int gapDeg) {
        if (r <= 0) return;
        int step = Math.max(2, 360 / Math.max(48, r));
        boolean on = true;
        int acc = 0;
        for (int i = 0; i < 360; i += step) {
            if (on) {
                double rad = Math.toRadians(i);
                int x = cx + (int) Math.round(r * Math.cos(rad));
                int y = cy + (int) Math.round(r * Math.sin(rad));
                c.blend(x, y, argb);
            }
            acc += step;
            if (on && acc >= dashDeg) { on = false; acc = 0; }
            else if (!on && acc >= gapDeg) { on = true; acc = 0; }
        }
    }

    /**
     * 扫描余晖扇：trail 度宽，头部最亮、尾部更长更淡。
     */
    public static void drawSweepFan(PixelCanvas c, int cx, int cy, int R, double scanDeg, double trailDeg, int rgb) {
        int rgbMasked = rgb & 0x00FFFFFF;
        int steps = Math.min(96, Math.max(28, (int) Math.abs(trailDeg)));
        for (int i = 0; i <= steps; i++) {
            double a = scanDeg - trailDeg * i / steps;
            float t = 1f - (float) i / steps; // 1=头部
            // 三次衰减：头部亮、尾部拖得更远
            float fall = t * t * t;
            int alpha = (int) (0x04 + 0x90 * fall);
            double rad = Math.toRadians(a);
            c.blendLine(cx, cy,
                    cx + (int) (R * Math.cos(rad)),
                    cy + (int) (R * Math.sin(rad)),
                    (alpha << 24) | rgbMasked);
        }
        // 主扫线 + 头部光斑
        double rad = Math.toRadians(scanDeg);
        int hx = cx + (int) (R * Math.cos(rad));
        int hy = cy + (int) (R * Math.sin(rad));
        c.line(cx, cy, hx, hy, 0xFF000000 | rgbMasked);
        c.blendLine(cx + 1, cy, hx + 1, hy, (0x88 << 24) | rgbMasked);
        if (PpiDetail.current().softGlow()) {
            c.softDisk(hx, hy, 5, (0x48 << 24) | rgbMasked);
            c.softDisk(cx, cy, 3, (0x28 << 24) | rgbMasked);
        }
    }

    /**
     * 荧光余辉扫描扇（PL-008 D4 CRT）：第 i 条线的年龄 = 落后扫描头的角度 / 角速度，
     * alpha = {@code 255·tailMax·I(age)}（{@link CrtPhosphor#persist} 两段指数），替代旧的 t³。
     *
     * @param degPerSec 天线角速度（°/s，&gt; 0）
     */
    public static void drawSweepFanPhosphor(PixelCanvas c, int cx, int cy, int R, double scanDeg, double trailDeg,
                                            int rgb, CrtPhosphor p, double degPerSec, float glowAlpha) {
        int rgbMasked = rgb & 0x00FFFFFF;
        double dps = degPerSec > 1e-3 ? degPerSec : 36.0;
        int steps = Math.min(96, Math.max(28, (int) Math.abs(trailDeg)));
        for (int i = steps; i >= 0; i--) {
            double off = trailDeg * i / steps;
            int alpha = p.tailAlpha(Math.abs(off) / dps);
            if (alpha <= 0) continue;
            double rad = Math.toRadians(scanDeg - off);
            c.blendLine(cx, cy,
                    cx + (int) (R * Math.cos(rad)),
                    cy + (int) (R * Math.sin(rad)),
                    (alpha << 24) | rgbMasked);
        }
        double rad = Math.toRadians(scanDeg);
        int hx = cx + (int) (R * Math.cos(rad));
        int hy = cy + (int) (R * Math.sin(rad));
        c.line(cx, cy, hx, hy, 0xFF000000 | rgbMasked);
        if (PpiDetail.current().softGlow()) {
            int ga = Math.max(0, Math.min(255, Math.round(glowAlpha * 255f)));
            c.softDisk(hx, hy, 4, (ga << 24) | rgbMasked);
        }
    }

    /**
     * CRT：强度跟 {@link OptClientSettings#crt()}；LOW LOD 跳过。
     * 与 OPT 墙屏共用档位（软键 FX）。
     */
    public static void drawCrt(PixelCanvas c, int pad, int scope, long now, int tintRgb) {
        PpiDetail d = PpiDetail.current();
        if (d == PpiDetail.LOW) return;
        OptClientSettings.Crt crt = OptClientSettings.crt();
        if (crt == OptClientSettings.Crt.OFF) return;

        int rgb = tintRgb & 0x00FFFFFF;
        int step = d == PpiDetail.HIGH ? 5 : 7;
        int lineA = Math.max(2, Math.min(28, (int) (crt.scan * (d == PpiDetail.HIGH ? 55 : 40))));
        for (int y = pad; y < pad + scope; y += step) {
            c.hLine(pad + 1, pad + scope - 1, y, (lineA << 24) | rgb);
        }
        int scanY = pad + (int) ((now / 42) % Math.max(1, scope));
        int bright = Math.max(8, Math.min(48, (int) (crt.scan * (d == PpiDetail.HIGH ? 140 : 100))));
        c.hLine(pad + 2, pad + scope - 2, scanY, (bright << 24) | rgb);
        if (scanY + 1 < pad + scope) {
            c.hLine(pad + 2, pad + scope - 2, scanY + 1, ((bright / 3) << 24) | rgb);
        }

        if (crt.vignette > 0.02f) {
            int va = Math.min(90, (int) (crt.vignette * 140));
            int cx = pad + scope / 2, cy = pad + scope / 2, R = scope / 2;
            for (int i = 0; i < 5; i++) {
                int rr = R - 2 - i * 3;
                if (rr <= 0) break;
                c.circle(cx, cy, rr, ((va / (i + 2)) << 24));
            }
        }

        if (crt.noise > 0.02f && d != PpiDetail.LOW) {
            int n = (int) (scope * scope * crt.noise * 0.00035f);
            n = Math.min(d == PpiDetail.HIGH ? 120 : 60, Math.max(8, n));
            drawNoise(c, pad + scope / 2, pad + scope / 2, scope / 2 - 2, pad, scope, now / 30, n, tintRgb);
        }
    }

    public enum BlipKind {
        CONTACT, TRACK, LOCK, HOSTILE, FRIENDLY, MISSILE, CUE
    }

    /**
     * 战术符号（替代纯方块 blip）。
     */
    public static void drawBlipSymbol(PixelCanvas c, int px, int py, int size, int argb, BlipKind kind) {
        if (c == null) return;
        int s = Math.max(2, size);
        int col = 0xFF000000 | (argb & 0x00FFFFFF);
        int glow = ((Math.min(0x80, (argb >>> 24) & 0xFF) / 2) << 24) | (argb & 0x00FFFFFF);
        if (PpiDetail.current().softGlow()) {
            c.softDisk(px, py, s + 3, glow);
        }
        switch (kind) {
            case LOCK -> {
                int h = s + 2;
                c.hLine(px - h, px - h / 3, py - h, col);
                c.hLine(px + h / 3, px + h, py - h, col);
                c.hLine(px - h, px - h / 3, py + h, col);
                c.hLine(px + h / 3, px + h, py + h, col);
                c.vLine(px - h, py - h, py - h / 3, col);
                c.vLine(px - h, py + h / 3, py + h, col);
                c.vLine(px + h, py - h, py - h / 3, col);
                c.vLine(px + h, py + h / 3, py + h, col);
                c.fill(px - 1, py - 1, px + 2, py + 2, col);
            }
            case TRACK -> {
                c.circle(px, py, s + 1, col);
                c.filledCircle(px, py, Math.max(1, s / 2), col);
            }
            case HOSTILE -> {
                // 菱形（敌）
                int[] hx = {px, px + s + 1, px, px - s - 1};
                int[] hy = {py - s - 1, py, py + s + 1, py};
                for (int i = 0; i < 4; i++) {
                    c.line(hx[i], hy[i], hx[(i + 1) % 4], hy[(i + 1) % 4], col);
                }
                c.fill(px - 1, py - 1, px + 2, py + 2, col);
            }
            case FRIENDLY -> {
                int r = s + 4;
                long ms = System.currentTimeMillis();
                int pulse = (int) Math.round((Math.sin(ms / 260.0) + 1.0) * 1.5);
                c.circle(px, py, r + 4 + pulse, col);
                c.circle(px, py, r + 2, col);
                c.circle(px, py, r, col);
                int d = Math.max(3, s + 1);
                c.line(px, py - d, px + d, py, col);
                c.line(px + d, py, px, py + d, col);
                c.line(px, py + d, px - d, py, col);
                c.line(px - d, py, px, py - d, col);
                c.line(px, py - r - 1, px, py - r - 5, col);
                c.line(px, py + r + 1, px, py + r + 5, col);
                c.line(px - r - 1, py, px - r - 5, py, col);
                c.line(px + r + 1, py, px + r + 5, py, col);
                c.filledCircle(px, py, Math.max(2, s / 2), col);
                c.fill(px - 1, py - 1, px + 2, py + 2, 0xFFFFFFFF);
            }
            case MISSILE -> {
                c.line(px - s, py - s, px + s, py + s, col);
                c.line(px + s, py - s, px - s, py + s, col);
                c.fill(px - 1, py - 1, px + 2, py + 2, col);
            }
            case CUE -> {
                int[] xs = {px, px + s + 1, px, px - s - 1};
                int[] ys = {py - s - 1, py, py + s + 1, py};
                for (int i = 0; i < 4; i++) {
                    c.line(xs[i], ys[i], xs[(i + 1) % 4], ys[(i + 1) % 4], col);
                }
            }
            default -> { // CONTACT / 不明：圆
                c.circle(px, py, s + 1, col);
                c.fill(px - 1, py - 1, px + 2, py + 2, col);
            }
        }
    }

    /** 新捕获扩散环（ageMs 0→~450） */
    public static void drawAcquirePing(PixelCanvas c, int px, int py, long ageMs, int rgb) {
        if (ageMs < 0 || ageMs > 480) return;
        float t = ageMs / 480f;
        int rad = 3 + (int) (t * 14);
        int a = (int) ((1f - t) * (1f - t) * 0xA0);
        c.circle(px, py, rad, (a << 24) | (rgb & 0x00FFFFFF));
        if (t < 0.55f) {
            c.circle(px, py, Math.max(2, rad - 3), ((a / 2) << 24) | (rgb & 0x00FFFFFF));
        }
    }

    /** 回放 scrub 条：底部进度 + 帧号 */
    public static void drawReplayScrub(PixelCanvas c, int pad, int scope, float scrub01, int frameIdx, int frameCount) {
        int contentRight = (int) (scope * PpiModeButtons.STRIP_U0);
        int y1 = pad + scope - 3;
        int y0 = y1 - 7;
        int x0 = pad + 4;
        int x1 = pad + contentRight - 4;
        if (x1 <= x0 + 8) return;
        c.fill(x0, y0, x1, y1, 0xCC021008);
        c.hLine(x0, x1 - 1, y0, 0xFF2A6050);
        c.hLine(x0, x1 - 1, y1 - 1, 0xFF2A6050);
        float p = Math.max(0f, Math.min(1f, scrub01));
        int fill = x0 + 1 + (int) ((x1 - x0 - 2) * p);
        c.fill(x0 + 1, y0 + 2, Math.max(x0 + 2, fill), y1 - 2, 0xFF3CFF9A);
        String lab = "RPL " + Math.max(1, frameIdx + 1) + "/" + Math.max(1, frameCount);
        PpiText.drawTiny(c, lab, x0 + 2, y0 + 1, 0xFFB8FFE0);
    }

    /** Brief paint flash ring when a blip is freshly illuminated. */
    public static void drawPaintFlash(PixelCanvas c, int px, int py, float intensity, int rgb) {
        if (intensity < 0.72f) return;
        float t = Math.min(1f, (intensity - 0.72f) / 0.28f);
        int a = (int) (t * 0x78);
        int rad = 5 + (int) (t * 6);
        c.circle(px, py, rad, (a << 24) | (rgb & 0x00FFFFFF));
        c.softDisk(px, py, rad + 2, ((a / 2) << 24) | (rgb & 0x00FFFFFF));
    }

    /** 磷光噪点 */
    public static void drawNoise(PixelCanvas c, int cx, int cy, int R, int pad, int scope, long seed, int count, int rgb) {
        if (!PpiDetail.current().noise()) return;
        int rgbM = rgb & 0x00FFFFFF;
        int nCount = PpiDetail.current() == PpiDetail.MED ? count / 2 : count;
        for (int i = 0; i < nCount; i++) {
            int n = (int) ((seed * 31L + i * 17L) & 0x7fffffff);
            int px = pad + 3 + (n % Math.max(1, scope - 6));
            int py = pad + 3 + ((n / Math.max(1, scope - 6)) % Math.max(1, scope - 6));
            if (Math.hypot(px - cx, py - cy) > R - 2) continue;
            int a = 0x0A + (n >> 8) % 0x20;
            c.blend(px, py, (a << 24) | rgbM);
        }
    }

    /**
     * 被 EA 干扰时的雪花。极坐标均匀落点，每帧换种子；走画布像素而不是 GUI quad。
     * 不看 {@link PpiDetail#noise()}，墙屏 MED/LOW 也要看得见。
     */
    public static void drawJamSnow(PixelCanvas c, int cx, int cy, int R, long nowMs) {
        if (c == null || R < 8) return;
        int n = switch (PpiDetail.current()) {
            case HIGH -> PpiDetail.isGui() ? 1800 : 1200;
            case MED -> 720;
            case LOW -> 360;
        };
        long s = nowMs * 0x9E3779B97F4A7C15L + 0xC2B2AE3D27D4EB4FL;
        int rMax = Math.max(4, R - 2);
        int rMax2 = rMax * rMax;
        for (int i = 0; i < n; i++) {
            s = s * 6364136223846793005L + 1L;
            int h = (int) (s >>> 32);
            double r = Math.sqrt((h & 0xFFFF) / 65535.0) * rMax;
            double a = (((h >>> 16) & 0xFFFF) / 65535.0) * (Math.PI * 2.0);
            int px = cx + (int) (Math.cos(a) * r);
            int py = cy + (int) (Math.sin(a) * r);
            boolean spark = (h & 7) == 0;
            int alpha = spark ? 0xE8 : (0x78 + ((h >> 8) & 0x6F));
            int rgb = spark ? 0xFFE8D0 : ((h & 1) == 0 ? 0xFF5533 : 0xCCAA66);
            c.set(px, py, (alpha << 24) | rgb);
            if (spark) {
                c.set(px + 1, py, (0xA0 << 24) | rgb);
                c.set(px, py + 1, (0xA0 << 24) | rgb);
            }
        }
        int bands = PpiDetail.current() == PpiDetail.LOW ? 3 : 7;
        for (int k = 0; k < bands; k++) {
            s = s * 6364136223846793005L + 1L;
            int yy = cy - rMax + (int) ((s >>> 33) % Math.max(1, rMax * 2));
            int a = 0x30 + (int) ((s >> 10) & 0x40);
            int col = (a << 24) | 0xFFAA88;
            for (int x = cx - rMax; x <= cx + rMax; x += 2) {
                int dx = x - cx;
                int dy = yy - cy;
                if (dx * dx + dy * dy > rMax2) continue;
                c.blend(x, yy, col);
            }
        }
        int ghosts = PpiDetail.current() == PpiDetail.LOW ? 8 : 22;
        for (int i = 0; i < ghosts; i++) {
            s = s * 6364136223846793005L + 1L;
            int h = (int) (s >>> 32);
            double r = ((h & 0xFF) / 255.0) * (rMax * 0.92);
            double a = (((h >>> 8) & 0xFF) / 255.0) * Math.PI * 2.0;
            int px = cx + (int) (Math.cos(a) * r);
            int py = cy + (int) (Math.sin(a) * r);
            int col = (h & 1) == 0 ? 0xC8FF5533 : 0xC8FFE8A0;
            c.fill(px - 1, py - 1, px + 2, py + 2, col);
        }
        int spokes = PpiDetail.current() == PpiDetail.LOW ? 3 : 6;
        for (int i = 0; i < spokes; i++) {
            s = s * 6364136223846793005L + 1L;
            double a = (((s >>> 32) & 0xFFFF) / 65535.0) * Math.PI * 2.0;
            int x1 = cx + (int) (Math.cos(a) * rMax * 0.22);
            int y1 = cy + (int) (Math.sin(a) * rMax * 0.22);
            int x2 = cx + (int) (Math.cos(a) * rMax);
            int y2 = cy + (int) (Math.sin(a) * rMax);
            c.line(x1, y1, x2, y2, 0x55FF6644);
        }
        if ((nowMs / 90L) % 2L == 0L) {
            PpiText.drawTiny(c, "JAMMED", cx - 14, cy - 5, 0xFFFF5533);
        }
    }

    /** 十字丝 + 中心点 */
    public static void drawCrosshair(PixelCanvas c, int cx, int cy, int R, int color) {
        int dim = (0x40 << 24) | (color & 0x00FFFFFF);
        c.hLine(cx - R + 6, cx + R - 6, cy, dim);
        c.vLine(cx, cy - R + 6, cy + R - 6, dim);
        c.hLine(cx - 6, cx + 6, cy, color);
        c.vLine(cx, cy - 6, cy + 6, color);
        c.filledCircle(cx, cy, 2, color);
    }

    public static void drawOwnShipDiamond(PixelCanvas c, int cx, int cy, int color) {
        int[] xs = {cx, cx + 5, cx, cx - 5};
        int[] ys = {cy - 6, cy, cy + 6, cy};
        for (int i = 0; i < 4; i++) {
            c.line(xs[i], ys[i], xs[(i + 1) % 4], ys[(i + 1) % 4], color);
        }
        c.softDisk(cx, cy, 4, (0x44 << 24) | (color & 0x00FFFFFF));
        c.fill(cx - 1, cy - 1, cx + 2, cy + 2, color);
    }

    /**
     * 本舰航向箭头。headingDeg 使用 PPI 坐标系（0=+X 东，90=+Z 南，与 atan2(dz,dx) 一致）。
     * 屏幕：上北下南，右东左西。
     */
    public static void drawHeadingArrow(PixelCanvas c, int cx, int cy, float headingDeg, int color) {
        drawHeadingArrow(c, cx, cy, headingDeg, color, 14);
    }

    public static void drawHeadingArrow(PixelCanvas c, int cx, int cy, float headingDeg, int color, int len) {
        double rad = Math.toRadians(headingDeg);
        double cos = Math.cos(rad), sin = Math.sin(rad);
        int tipX = cx + (int) (cos * len);
        int tipY = cy + (int) (sin * len);
        int col = 0xFF000000 | (color & 0x00FFFFFF);
        c.line(cx, cy, tipX, tipY, col);
        double left = rad + 2.5;
        double right = rad - 2.5;
        int hx = tipX - (int) (Math.cos(rad) * Math.max(3, len / 3));
        int hy = tipY - (int) (Math.sin(rad) * Math.max(3, len / 3));
        int wing = Math.max(3, len / 4);
        c.line(tipX, tipY, hx + (int) (Math.cos(left) * wing), hy + (int) (Math.sin(left) * wing), col);
        c.line(tipX, tipY, hx + (int) (Math.cos(right) * wing), hy + (int) (Math.sin(right) * wing), col);
        c.softDisk(tipX, tipY, Math.max(1, len / 7), (0x66 << 24) | (color & 0x00FFFFFF));
    }

    /**
     * Minecraft yaw → PPI heading（0=东/+X，90=南/+Z）。
     * MC：0=南(+Z)，yaw 增大=向右转；PPI：atan2(z,x)。
     * 正确：ppi = yaw + 90（旧式 90−yaw 会左右对调）。
     */
    public static float playerYawToPpiHeading(float yRot) {
        return wrapDeg(yRot + 90f);
    }

    public static float worldDirToPpiHeading(double dx, double dz) {
        return wrapDeg((float) Math.toDegrees(Math.atan2(dz, dx)));
    }

    public static float angularDiffDeg(float a, float b) {
        float d = Math.abs(wrapDeg(a) - wrapDeg(b));
        if (d > 180f) d = 360f - d;
        return d;
    }

    /**
     * 航向指示：亮色粗箭头=本机视角（会随转头动）；细箭头=船头（多人一致）。
     * @return 主显示角（玩家视角，用于 HDG 数字）
     */
    public static float drawOwnHeading(PixelCanvas c, int cx, int cy,
                                       @Nullable BlockPos shipHint,
                                       int lookColor, int shipColor) {
        Minecraft mc = Minecraft.getInstance();
        float look = mc.player != null ? playerYawToPpiHeading(mc.player.getYRot()) : 270f;

        float shipHdg = Float.NaN;
        if (mc.level != null && shipHint != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, shipHint);
            if (ship != null) {
                Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
                if (fwd != null) {
                    shipHdg = worldDirToPpiHeading(fwd.x, fwd.z);
                }
            }
        }

        // 船头细线（不挡视角箭头）
        if (!Float.isNaN(shipHdg) && angularDiffDeg(shipHdg, look) > 4f) {
            drawHeadingArrow(c, cx, cy, shipHdg, shipColor, 10);
        }
        // 玩家视角：主箭头，转头必动
        drawHeadingArrow(c, cx, cy, look, lookColor, 15);
        return look;
    }

    public static float wrapDeg(float a) {
        while (a < 0f) a += 360f;
        while (a >= 360f) a -= 360f;
        return a;
    }

    /** Fade trail polyline from older → newer points (normalized 0–1 → pixel via cx,cy,R). */
    public static void drawTrail(PixelCanvas c, int cx, int cy, int R,
                                 java.util.List<PpiTrailStore.Point> pts, int rgb) {
        if (pts == null || pts.size() < 2 || R <= 0) return;
        int rgbM = rgb & 0x00FFFFFF;
        long now = System.currentTimeMillis();
        int prevX = Integer.MIN_VALUE, prevY = Integer.MIN_VALUE;
        for (int i = 0; i < pts.size(); i++) {
            PpiTrailStore.Point p = pts.get(i);
            int px = cx + (int) ((p.nx - 0.5f) * 2f * R);
            int py = cy + (int) ((p.ny - 0.5f) * 2f * R);
            float age = Math.min(1f, (now - p.timeMs) / 2500f);
            int a = (int) ((0x18 + 0x70 * (1f - age)) * ((i + 1f) / pts.size()));
            if (prevX != Integer.MIN_VALUE) {
                c.blendLine(prevX, prevY, px, py, (a << 24) | rgbM);
            }
            prevX = px;
            prevY = py;
        }
    }

    public static void drawSelectionBox(PixelCanvas c, int px, int py, int half, int color) {
        int h = Math.max(3, half);
        int col = 0xFF000000 | (color & 0x00FFFFFF);
        c.hLine(px - h, px + h, py - h, col);
        c.hLine(px - h, px + h, py + h, col);
        c.vLine(px - h, py - h, py + h, col);
        c.vLine(px + h, py - h, py + h, col);
    }

    private static int brighten(int argb, int amount) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, ((argb >>> 16) & 0xFF) + amount);
        int g = Math.min(255, ((argb >>> 8) & 0xFF) + amount);
        int b = Math.min(255, (argb & 0xFF) + amount);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
