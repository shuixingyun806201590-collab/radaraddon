package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.gal.GalPortraits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * ?? / ?????????? * ??????????????????????????? */
public final class RadarGuiTheme {

    private RadarGuiTheme() {}

    public static final int C_BG = 0xF0030806;
    public static final int C_BG_MID = 0xFF071210;
    public static final int C_BG_LIGHT = 0xFF0C1A12;
    public static final int C_HEADER = 0xF0050C08;
    public static final int C_BORDER = 0xFF2A5038;
    public static final int C_BORDER_SOFT = 0x552A8050;
    public static final int C_ACCENT = 0xFF3CFF6A;
    public static final int C_ACCENT_DIM = 0xFF1A8038;
    public static final int C_ACCENT_GLOW = 0x443CFF6A;
    public static final int C_TEXT = 0xFFB8E8C0;
    public static final int C_MUTED = 0xFF4A7058;
    public static final int C_WARN = 0xFFFF6040;
    public static final int C_TNO = 0xFF3CFF6A;
    public static final int C_TNO_DIM = 0xFF1A8038;
    public static final int C_TNO_LOCK = 0xFF2A4030;
    public static final int C_GREEN = 0xFF3CFF6A;
    public static final int C_AMBER = 0xFFE8A830;
    public static final int C_BTN = 0xFF0C1810;
    public static final int C_BTN_HOVER = 0xFF142820;
    public static final int C_BTN_SELECTED = 0xFF0A2818;
    public static final int C_BTN_DISABLED = 0xFF101410;
    public static final int C_SCOPE = 0xE0040C08;
    public static final int C_SCOPE_FRAME = 0xFF060C08;
    public static final int C_LIST_BG = 0xAA050C08;
    public static final int C_ROW_HOVER = 0x333CFF6A;
    public static final int C_ROW_SEL = 0x5530A050;

    /**
     * ???????????????{@code [width, height]}?GUI ?????     * @param fill ????????????0.92??.98
     */
    public static int[] fitWindow(int screenW, int screenH, float fill, int minW, int minH) {
        int availW = Math.max(minW, screenW - 8);
        int availH = Math.max(minH, screenH - 8);
        int w = Mth.clamp((int) (availW * fill), minW, availW);
        int h = Mth.clamp((int) (availH * fill), minH, availH);
        return new int[]{w, h};
    }
    public static final int C_GRID = 0x223CFF6A;
    public static final int C_SWEEP = 0xFF3CFF6A;
    public static final int C_BRASS = 0xFFC4A35A;
    public static final int C_BRASS_HI = 0xFFE8D5A0;
    public static final int C_NAVY = 0xE00A1624;
    public static final int C_NAVY_EDGE = 0xFF3A5A78;

    public static final int HEADER_H = 20;

    private static ResourceLocation SCAN_TEX;
    private static final int SCAN_TEX_H = 1024;

    private static float pulse01() {
        return 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 420.0);
    }

    public static void drawWindow(GuiGraphics g, int x, int y, int w, int h) {
        drawWindow(g, x, y, w, h, false);
    }

    /** @param lite ???????????????????????????*/
    public static void drawWindow(GuiGraphics g, int x, int y, int w, int h, boolean lite) {
        // ????
        g.fill(x + 4, y + 4, x + w + 4, y + h + 4, 0x70000000);
        g.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x40000000);

        // ????
        g.fillGradient(x, y, x + w, y + h, C_BG, C_BG_LIGHT);

        // ??
        g.fill(x, y, x + w, y + HEADER_H, C_HEADER);
        g.fillGradient(x, y, x + w, y + HEADER_H, 0x223CFF6A, 0x00000000);
        float p = pulse01();
        int accentLine = (0x50 + (int) (0x40 * p)) << 24 | 0x3CFF6A;
        g.fill(x + 1, y + HEADER_H - 1, x + w - 1, y + HEADER_H, accentLine);
        g.fill(x + 10, y + 5, x + w - 10, y + 6, 0x183CFF6A);

        // ?? + ????
        drawBorder(g, x, y, w, h, C_BORDER);
        int glowA = 0x28 + (int) (0x28 * p);
        drawBorder(g, x + 1, y + 1, w - 2, h - 2, (glowA << 24) | 0x3CFF6A);

        if (!lite) {
            drawScanlines(g, x + 2, y + HEADER_H, w - 4, h - HEADER_H - 2);
            drawVignette(g, x + 2, y + HEADER_H, w - 4, h - HEADER_H - 2);
        }

        // ??
        drawCornerBrackets(g, x, y, w, h, C_ACCENT, 12);
    }

    private static void drawVignette(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + 6, 0x28000000);
        g.fill(x, y + h - 6, x + w, y + h, 0x28000000);
        g.fill(x, y, x + 5, y + h, 0x18000000);
        g.fill(x + w - 5, y, x + w, y + h, 0x18000000);
    }

    public static void drawCornerBrackets(GuiGraphics g, int x, int y, int w, int h, int c, int len) {
        int t = 2;
        // TL
        g.fill(x + 2, y + 2, x + 2 + len, y + 2 + t, c);
        g.fill(x + 2, y + 2, x + 2 + t, y + 2 + len, c);
        // TR
        g.fill(x + w - 2 - len, y + 2, x + w - 2, y + 2 + t, c);
        g.fill(x + w - 2 - t, y + 2, x + w - 2, y + 2 + len, c);
        // BL
        g.fill(x + 2, y + h - 2 - t, x + 2 + len, y + h - 2, c);
        g.fill(x + 2, y + h - 2 - len, x + 2 + t, y + h - 2, c);
        // BR
        g.fill(x + w - 2 - len, y + h - 2 - t, x + w - 2, y + h - 2, c);
        g.fill(x + w - 2 - t, y + h - 2 - len, x + w - 2, y + h - 2, c);
    }

    public static void drawScanlines(GuiGraphics g, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        ensureScanTex();
        if (SCAN_TEX != null) {
            RenderSystem.enableBlend();
            int y0 = y;
            int left = h;
            while (left > 0) {
                int slice = Math.min(left, SCAN_TEX_H);
                g.blit(SCAN_TEX, x, y0, w, slice, 0f, 0f, 2, slice, 2, SCAN_TEX_H);
                y0 += slice;
                left -= slice;
            }
        }
        long t = System.currentTimeMillis();
        int phase = (int) ((t / 40) % Math.max(1, h));
        if (phase < h - 8) {
            g.fill(x, y + phase, x + w, y + phase + 1, 0x143CFF6A);
            g.fill(x, y + phase + 1, x + w, y + phase + 3, 0x083CFF6A);
        }
    }

    private static void ensureScanTex() {
        if (SCAN_TEX != null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, 2, SCAN_TEX_H, false);
        int dark = (0x08 << 24);
        for (int yy = 0; yy < SCAN_TEX_H; yy++) {
            int px = (yy % 3 == 0) ? dark : 0;
            img.setPixelRGBA(0, yy, px);
            img.setPixelRGBA(1, yy, px);
        }
        DynamicTexture tex = new DynamicTexture(img);
        tex.setFilter(false, false);
        SCAN_TEX = new ResourceLocation("radaraddon", "dynamic/gui_scanlines");
        mc.getTextureManager().register(SCAN_TEX, tex);
    }

    public static void drawTitle(GuiGraphics g, Font font, String title, int left, int top, int width) {
        int tw = font.width(title);
        int cx = left + width / 2;
        g.drawString(font, title, cx - tw / 2, top + 6, C_ACCENT, false);
        // ??????
        g.fill(cx - tw / 2 - 4, top + 15, cx + tw / 2 + 4, top + 16, 0x333CFF6A);
    }

    public static void drawSectionLabel(GuiGraphics g, Font font, String label, int x, int y, int w) {
        g.fill(x, y, x + w, y + 12, 0x88050C14);
        float p = pulse01();
        int bar = (0x90 + (int) (0x40 * p)) << 24 | 0x3CFF6A;
        g.fill(x, y, x + 2, y + 12, bar);
        g.fill(x + 2, y, x + 3, y + 12, C_ACCENT_GLOW);
        g.drawString(font, label, x + 6, y + 2, C_ACCENT, false);
        int lx = x + 6 + font.width(label) + 6;
        if (lx < x + w - 4) {
            g.fill(lx, y + 5, x + w - 3, y + 6, 0x283CFF6A);
            g.fill(x + w - 8, y + 4, x + w - 3, y + 8, 0x443CFF6A);
        }
    }

    public static void drawScopeWell(GuiGraphics g, int x, int y, int size) {
        g.fill(x - 3, y - 3, x + size + 3, y + size + 3, C_SCOPE_FRAME);
        g.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0xFF0A141C);
        g.fill(x, y, x + size, y + size, C_SCOPE);
        // ?????????????
        for (int i = 20; i < size; i += 40) {
            g.fill(x + i, y + 1, x + i + 1, y + size - 1, 0x083CFF6A);
            g.fill(x + 1, y + i, x + size - 1, y + i + 1, 0x083CFF6A);
        }
        drawBorder(g, x - 2, y - 2, size + 4, size + 4, C_BORDER);
        g.fill(x - 2, y - 2, x + 6, y - 1, C_ACCENT);
        g.fill(x + size - 4, y + size + 1, x + size + 2, y + size + 2, C_ACCENT_DIM);
    }

    public static void drawSweepTrail(GuiGraphics g, int cx, int cy, int radius, double scanAngleDeg, double trailDeg) {
        double mag = Math.abs(trailDeg);
        if (mag < 0.5) mag = 0.5;
        double dir = trailDeg >= 0 ? 1.0 : -1.0;
        int step = mag > 40 ? 5 : 4;
        for (double i = step; i < mag; i += step) {
            double a = scanAngleDeg - dir * i;
            double t = 1.0 - i / mag;
            int alpha = (int) (0x06 + 0x28 * t * t);
            int color = (alpha << 24) | 0x3CFF6A;
            double rad = Math.toRadians(a);
            int px = (int) (cx + radius * Math.cos(rad));
            int py = (int) (cy + radius * Math.sin(rad));
            drawLine(g, cx, cy, px, py, color);
        }
        double rad = Math.toRadians(scanAngleDeg);
        int x2 = (int) (cx + radius * Math.cos(rad));
        int y2 = (int) (cy + radius * Math.sin(rad));
        drawLine(g, cx, cy, x2, y2, C_SWEEP);
        g.fill(x2 - 1, y2 - 1, x2 + 2, y2 + 2, 0xCC3CFF6A);
        drawArc(g, cx, cy, radius, scanAngleDeg - 3 * dir, scanAngleDeg + dir, 0x663CFF6A);
    }

    /** ??????????????????*/
    public static void drawOwnship(GuiGraphics g, int cx, int cy, int color) {
        // ????????
        g.fill(cx, cy - 5, cx + 1, cy + 4, color);
        g.fill(cx - 3, cy - 1, cx + 4, cy, color);
        g.fill(cx - 2, cy + 3, cx + 3, cy + 4, color);
        g.fill(cx - 1, cy - 4, cx + 2, cy - 2, color);
    }

    /** ?????????*/
    public static void drawMissileMark(GuiGraphics g, int cx, int cy, int color) {
        for (int i = -3; i <= 3; i++) {
            g.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, color);
            g.fill(cx + i, cy - i, cx + i + 1, cy - i + 1, color);
        }
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, color);
    }

    /** ?????????*/
    public static void drawHostileTri(GuiGraphics g, int cx, int cy, int half, int color) {
        for (int i = 0; i <= half; i++) {
            int w = i;
            g.fill(cx - w, cy - half + i, cx + w + 1, cy - half + i + 1, color);
        }
    }

    /** PPI ???????*/
    public static void drawCompassRose(GuiGraphics g, Font font, int cx, int cy, int r) {
        g.drawString(font, "N", cx - 3, cy - r + 3, C_ACCENT, false);
        g.drawString(font, "S", cx - 3, cy + r - 10, C_MUTED, false);
        g.drawString(font, "W", cx - r + 3, cy - 4, C_MUTED, false);
        g.drawString(font, "E", cx + r - 8, cy - 4, C_MUTED, false);
    }

    /** ??????km???*/
    public static void drawRangeLabel(GuiGraphics g, Font font, int cx, int cy, int r, String text, int color) {
        g.drawString(font, text, cx + 3, cy - r - 1, color, false);
    }

    public static void drawInsetPanel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, C_LIST_BG);
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, 0x1800A0C0, 0x08000000);
        drawBorder(g, x, y, w, h, C_BORDER_SOFT);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x333CFF6A);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x143CFF6A);
        g.fill(x + 1, y + 1, x + 2, y + h - 1, 0x223CFF6A);
    }

    /** ??????*/
    public static void drawListRow(GuiGraphics g, int x, int y, int w, int h,
                                   boolean selected, boolean hover, int accent) {
        if (selected) {
            g.fill(x, y, x + w, y + h, C_ROW_SEL);
            g.fill(x, y, x + w, y + 1, 0x663CFF6A);
            g.fill(x, y + h - 1, x + w, y + h, 0x443CFF6A);
        } else if (hover) {
            g.fill(x, y, x + w, y + h, C_ROW_HOVER);
        }
        drawRowAccent(g, x, y, h, accent);
        if (selected) {
            g.fill(x + 2, y + 1, x + 3, y + h - 1, 0x883CFF6A);
        }
    }

    public static void drawScrollbar(GuiGraphics g, int x, int y, int h, int scroll, int total, int visible) {
        if (total <= visible || visible <= 0) return;
        g.fill(x, y, x + 3, y + h, 0x55000000);
        drawBorder(g, x - 1, y - 1, 5, h + 2, 0x333CFF6A);
        int track = Math.max(10, (h * visible) / total);
        int maxScroll = Math.max(1, total - visible);
        int thumbY = y + (int) ((h - track) * (scroll / (float) maxScroll));
        g.fill(x, thumbY, x + 3, thumbY + track, C_ACCENT_DIM);
        g.fill(x, thumbY, x + 2, thumbY + track, C_ACCENT);
        g.fill(x, thumbY, x + 3, thumbY + 1, 0x88FFFFFF);
    }

    public static void drawEmptyPlaceholder(GuiGraphics g, Font font, int x, int y, int w, int h, String primary) {
        for (int i = 8; i < w; i += 12) {
            g.fill(x + i, y + 4, x + i + 1, y + h - 4, 0x103CFF6A);
        }
        for (int j = 8; j < h; j += 12) {
            g.fill(x + 4, y + j, x + w - 4, y + j + 1, 0x103CFF6A);
        }
        long t = System.currentTimeMillis();
        int dots = (int) ((t / 400) % 4);
        String anim = primary + ".".repeat(dots);
        int tw = font.width(anim);
        g.drawString(font, anim, x + (w - tw) / 2, y + h / 2 - 8, C_MUTED, false);
        String sub = "WAITING FOR RETURNS";
        int sw = font.width(sub);
        g.drawString(font, sub, x + (w - sw) / 2, y + h / 2 + 4, 0xFF3A5060, false);
        float pulse = (float) (0.35 + 0.35 * Math.sin(t / 350.0));
        int a = (int) (0x30 + 0x50 * pulse) << 24;
        g.fill(x + 2, y + 2, x + w - 2, y + 3, a | 0x3CFF6A);
    }

    /** @return chip width for chaining */
    public static int drawChip(GuiGraphics g, Font font, String text, int x, int y, int color) {
        int padX = 5;
        int tw = font.width(text);
        int w = tw + padX * 2 + 3;
        int h = 12;
        int bg = (0xC0 << 24) | darken(color, 0.55f);
        int border = (0xE0 << 24) | (color & 0x00FFFFFF);
        drawRoundedRect(g, x, y, w, h, bg, border);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x33FFFFFF);
        g.drawString(font, text, x + padX + 2, y + 2, color, false);
        return w;
    }

    private static int darken(int argb, float factor) {
        int r = (int) (((argb >> 16) & 0xFF) * factor);
        int green = (int) (((argb >> 8) & 0xFF) * factor);
        int b = (int) ((argb & 0xFF) * factor);
        return (r << 16) | (green << 8) | b;
    }

    /** ????????????????????????*/
    public static void drawScopeWellClean(GuiGraphics g, int x, int y, int size) {
        g.fill(x - 3, y - 3, x + size + 3, y + size + 3, C_SCOPE_FRAME);
        g.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0xFF0A141C);
        g.fillGradient(x, y, x + size, y + size, 0xFF061018, 0xFF0A1C28);
        drawBorder(g, x - 2, y - 2, size + 4, size + 4, C_BORDER);
        g.fill(x - 2, y - 2, x + 8, y - 1, C_ACCENT);
        g.fill(x + size - 6, y + size + 1, x + size + 2, y + size + 2, C_ACCENT_DIM);
    }

    /** RWR ???????????????????*/
    public static void drawRwrSectorBase(GuiGraphics g, int cx, int cy, int r) {
        for (int i = 0; i < 8; i++) {
            int fill = (i & 1) == 0 ? 0x1800A0C0 : 0x0C006080;
            fillWedge(g, cx, cy, r, i * 45.0, i * 45.0 + 45.0, 4, fill);
        }
        drawCircleThick(g, cx, cy, r, 0x883CFF6A);
        drawCircle(g, cx, cy, r / 2, 0x333CFF6A);
    }

    /**
     * ???????? + ????+ ???????????????     */
    public static void drawCleanSweep(GuiGraphics g, int cx, int cy, int radius, double angleDeg) {
        double trail = 18.0;
        for (int i = 0; i < 4; i++) {
            double t = i / 3.0;
            double a = angleDeg - trail * (1.0 - t);
            int alpha = (int) (0x08 + 0x50 * t);
            double rad = Math.toRadians(a);
            drawLine(g, cx, cy,
                    (int) (cx + radius * Math.cos(rad)),
                    (int) (cy + radius * Math.sin(rad)),
                    (alpha << 24) | 0x3CFF6A);
        }
        double rad = Math.toRadians(angleDeg);
        int x2 = (int) (cx + radius * Math.cos(rad));
        int y2 = (int) (cy + radius * Math.sin(rad));
        drawLine(g, cx, cy, x2, y2, 0xFF3CFF6A);
        drawLine(g, cx + 1, cy, x2 + 1, y2, 0x883CFF6A);
        drawArc(g, cx, cy, radius, angleDeg - 8, angleDeg + 2, 0xCC3CFF6A);
        // ????
        g.fill(x2 - 1, y2 - 1, x2 + 2, y2 + 2, 0xFFFFFFFF);
    }

    /** ???????? + ?????+ ??????*/
    public static void drawResourceCard(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        String label, String value, int accent,
                                        float progress, int barColor) {
        g.fillGradient(x, y, x + w, y + h, 0xE0081828, 0xE0040C14);
        drawBorder(g, x, y, w, h, 0x662A6078);
        g.fill(x, y, x + 3, y + h, accent);
        g.fill(x + 3, y, x + 4, y + h, (0x40 << 24) | (accent & 0xFFFFFF));
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x443CFF6A);
        g.drawString(font, label, x + 8, y + 5, C_MUTED, false);
        g.drawString(font, value, x + 8, y + 17, 0xFFFFFFFF, false);
        drawProgressBar(g, x + 8, y + h - 11, w - 16, 6, barColor, progress);
    }

    /** ????????????+ ??????????????*/
    public static void drawEmptyContacts(GuiGraphics g, Font font, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xAA061018, 0x88040C14);
        long t = System.currentTimeMillis();
        // ????
        int band = (int) ((t / 30) % Math.max(1, w - 8));
        g.fill(x + 4 + band, y + 4, x + 4 + Math.min(48, w - 8 - band), y + 6, 0x663CFF6A);
        g.fill(x + 4, y + 8, x + w - 4, y + 9, 0x223CFF6A);

        g.drawString(font, "CONTACT SEARCH", x + 10, y + 14, C_ACCENT, false);
        float prog = (t % 2200L) / 2200f;
        drawProgressBar(g, x + 10, y + 28, w - 20, 8, C_ACCENT, prog);

        int dots = (int) ((t / 400) % 4);
        String scanning = "SCANNING" + ".".repeat(dots);
        g.drawString(font, scanning, x + 10, y + 42, C_MUTED, false);

        String[] tips = {
                "CLICK SCOPE TO SLEW",
                "RANGE 500m DEFAULT",
                "TWS FOR SECTOR TRACK"
        };
        int ty = y + 58;
        for (String tip : tips) {
            g.fill(x + 10, ty + 2, x + 12, ty + 8, C_ACCENT_DIM);
            g.drawString(font, tip, x + 16, ty, C_TEXT, false);
            ty += 14;
        }
    }

    public static void drawMetricTile(GuiGraphics g, Font font, int x, int y, int w, int h,
                                      String label, String value, int valueColor) {
        g.fill(x, y, x + w, y + h, 0xCC061018);
        drawBorder(g, x, y, w, h, 0x6600AACC);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x333CFF6A);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, C_ACCENT_DIM);
        if (h >= 28) {
            g.drawString(font, label, x + 8, y + 4, C_MUTED, false);
            g.drawString(font, value, x + 8, y + 15, valueColor, false);
        } else {
            // ?????????????
            String line = label + " " + value;
            g.drawString(font, line, x + 8, y + (h - 8) / 2, valueColor, false);
        }
    }

    public static void drawStatusBar(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0x88000810);
        g.fill(x, y + h - 1, x + w, y + h, 0x333CFF6A);
        g.fill(x, y, x + w, y + 1, 0x223CFF6A);
    }

    public static void drawLabeledBar(GuiGraphics g, Font font, String label, int x, int y, int barW,
                                      float progress, int fillColor, String rightText, int rightColor) {
        g.drawString(font, label, x, y, C_MUTED, false);
        int barX = x + font.width(label) + 4;
        drawProgressBar(g, barX, y + 1, barW, 7, fillColor, progress);
        if (rightText != null && !rightText.isEmpty()) {
            g.drawString(font, rightText, barX + barW + 4, y, rightColor, false);
        }
    }

    public static void drawFloatingWell(GuiGraphics g, int x, int y, int size, boolean active) {
        int frame = active ? C_AMBER : C_SCOPE_FRAME;
        g.fill(x - 4, y - 4, x + size + 4, y + size + 4, frame);
        g.fill(x - 2, y - 2, x + size + 2, y + size + 2, 0xFF0A141C);
        g.fill(x, y, x + size, y + size, C_SCOPE);
        drawBorder(g, x - 3, y - 3, size + 6, size + 6, active ? C_AMBER : C_BORDER);
        if (active) {
            g.fill(x - 3, y - 3, x + 8, y - 2, C_AMBER);
            g.fill(x + size - 5, y + size + 2, x + size + 3, y + size + 3, C_AMBER);
        } else {
            g.fill(x - 3, y - 3, x + 6, y - 2, C_ACCENT);
        }
    }

    public static void drawProgressBar(GuiGraphics g, int x, int y, int w, int h, int fillColor, float progress) {
        g.fill(x, y, x + w, y + h, 0xFF0C141C);
        drawBorder(g, x, y, w, h, 0x66000000);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x183CFF6A);
        int fw = (int) (w * Mth.clamp(progress, 0f, 1f));
        if (fw > 0) {
            int end = x + Math.max(2, fw - (fw >= w ? 1 : 0));
            g.fillGradient(x + 1, y + 1, end, y + h - 1, fillColor, darken(fillColor | 0xFF000000, 0.7f) | 0xFF000000);
            g.fill(x + 1, y + 1, end, y + 2, 0x66FFFFFF);
            // ????
            if (fw < w && fw > 3) {
                g.fill(end - 2, y + 1, end, y + h - 1, 0xAAFFFFFF);
            }
        }
    }

    public static void drawLamp(GuiGraphics g, int x, int y, int size, int color, boolean on) {
        g.fill(x, y, x + size, y + size, 0xFF111111);
        if (on) {
            g.fill(x + 1, y + 1, x + size - 1, y + size - 1, color);
            g.fill(x + 1, y + 1, x + size - 1, y + 2, 0x66FFFFFF);
        } else {
            g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0xFF333333);
        }
    }

    public static void drawRowAccent(GuiGraphics g, int x, int y, int h, int color) {
        g.fill(x, y, x + 2, y + h, color);
        g.fill(x + 2, y, x + 3, y + h, (0x40 << 24) | (color & 0xFFFFFF));
    }

    public static void drawBorder(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 2, y, x + w - 2, y + 1, color);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
        g.fill(x, y + 2, x + 1, y + h - 2, color);
        g.fill(x + w - 1, y + 2, x + w, y + h - 2, color);
        g.fill(x + 1, y + 1, x + 2, y + 2, color);
        g.fill(x + w - 2, y + 1, x + w - 1, y + 2, color);
        g.fill(x + 1, y + h - 2, x + 2, y + h - 1, color);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, color);
    }

    public static void drawRoundedRect(GuiGraphics g, int x, int y, int w, int h, int color, int borderColor) {
        g.fill(x + 1, y, x + w - 1, y + h, color);
        g.fill(x, y + 1, x + w, y + h - 1, color);
        g.fill(x + 1, y, x + w - 1, y + 1, borderColor);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, borderColor);
        g.fill(x, y + 1, x + 1, y + h - 1, borderColor);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, borderColor);
    }

    /** ?????????? 2px ????????????????*/
    public static int circleStepDeg(int radius) {
        if (radius <= 0) return 30;
        int step = Math.max(2, (int) Math.ceil(180.0 / (Math.PI * Math.max(1, radius))));
        return Math.min(12, step);
    }

    public static void drawCircle(GuiGraphics g, int cx, int cy, int r, int color) {
        if (r <= 0) return;
        int step = circleStepDeg(r);
        for (int i = 0; i < 360; i += step) {
            double rad = Math.toRadians(i);
            int px = (int) (cx + r * Math.cos(rad));
            int py = (int) (cy + r * Math.sin(rad));
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    public static void drawCircleThick(GuiGraphics g, int cx, int cy, int r, int color) {
        drawCircle(g, cx, cy, r, color);
        if (r > 4) drawCircle(g, cx, cy, r - 1, (color & 0x00FFFFFF) | (((color >>> 24) * 2 / 3) << 24));
    }

    /** ??????????stepDeg ?? 2????*/
    public static void fillWedge(GuiGraphics g, int cx, int cy, int r,
                                 double startDeg, double endDeg, int stepDeg, int color) {
        if (r <= 0 || endDeg <= startDeg) return;
        int step = Math.max(1, stepDeg);
        for (double a = startDeg; a <= endDeg; a += step) {
            double rad = Math.toRadians(a);
            int x = (int) (cx + r * Math.cos(rad));
            int y = (int) (cy + r * Math.sin(rad));
            drawLine(g, cx, cy, x, y, color);
        }
    }

    /** ??????*/
    public static void drawArc(GuiGraphics g, int cx, int cy, int r,
                               double startDeg, double endDeg, int color) {
        if (r <= 0) return;
        int step = Math.max(1, circleStepDeg(r) / 2);
        for (double a = startDeg; a <= endDeg; a += step) {
            double rad = Math.toRadians(a);
            int px = (int) (cx + r * Math.cos(rad));
            int py = (int) (cy + r * Math.sin(rad));
            g.fill(px, py, px + 2, py + 2, color);
        }
    }

    /** ???????? + ?????*/
    public static void drawCompassTicks(GuiGraphics g, int cx, int cy, int r, int color, int dimColor) {
        for (int a = 0; a < 360; a += 15) {
            boolean major = (a % 45) == 0;
            double rad = Math.toRadians(a);
            double cos = Math.cos(rad), sin = Math.sin(rad);
            int r0 = major ? r - 6 : r - 3;
            int x0 = (int) (cx + r0 * cos);
            int y0 = (int) (cy + r0 * sin);
            int x1 = (int) (cx + r * cos);
            int y1 = (int) (cy + r * sin);
            drawLine(g, x0, y0, x1, y1, major ? color : dimColor);
        }
    }

    /** ???????*/
    public static void drawDiamond(GuiGraphics g, int cx, int cy, int half, int color) {
        for (int i = 0; i <= half; i++) {
            int w = half - i;
            g.fill(cx - w, cy - i, cx + w + 1, cy - i + 1, color);
            if (i > 0) g.fill(cx - w, cy + i, cx + w + 1, cy + i + 1, color);
        }
    }

    /** ?????????????*/
    public static void drawCornerBox(GuiGraphics g, int cx, int cy, int size, int lineLen, int thick, int color) {
        int half = size / 2;
        int x0 = cx - half, y0 = cy - half;
        int x1 = cx + half, y1 = cy + half;
        g.fill(x0, y0, x0 + lineLen, y0 + thick, color);
        g.fill(x0, y0, x0 + thick, y0 + lineLen, color);
        g.fill(x1 - lineLen, y0, x1, y0 + thick, color);
        g.fill(x1 - thick, y0, x1, y0 + lineLen, color);
        g.fill(x0, y1 - thick, x0 + lineLen, y1, color);
        g.fill(x0, y1 - lineLen, x0 + thick, y1, color);
        g.fill(x1 - lineLen, y1 - thick, x1, y1, color);
        g.fill(x1 - thick, y1 - lineLen, x1, y1, color);
    }

    /** ????????/???????*/
    public static void drawPulseRings(GuiGraphics g, int cx, int cy, int baseR, int color, long tMs) {
        float phase = (tMs % 900L) / 900f;
        for (int i = 0; i < 2; i++) {
            float p = (phase + i * 0.5f) % 1f;
            int rr = baseR + (int) (p * 18);
            int a = (int) ((1f - p) * 0x70);
            drawCircle(g, cx, cy, rr, (a << 24) | (color & 0x00FFFFFF));
        }
    }

    /** ???????? drawSweepTrail ??????? HUD???*/
    public static void drawSweepLite(GuiGraphics g, int cx, int cy, int radius, double angleDeg, double trailDeg) {
        double start = angleDeg - trailDeg;
        int spokes = Math.max(4, (int) (trailDeg / 6.0));
        for (int i = 0; i <= spokes; i++) {
            double t = i / (double) spokes;
            double a = start + trailDeg * t;
            int alpha = (int) (0x06 + 0x40 * t);
            double rad = Math.toRadians(a);
            int px = (int) (cx + radius * Math.cos(rad));
            int py = (int) (cy + radius * Math.sin(rad));
            drawLine(g, cx, cy, px, py, (alpha << 24) | 0x3CFF6A);
        }
        double rad = Math.toRadians(angleDeg);
        int x2 = (int) (cx + radius * Math.cos(rad));
        int y2 = (int) (cy + radius * Math.sin(rad));
        drawLine(g, cx, cy, x2, y2, C_SWEEP);
    }

    public static void drawDashedLine(GuiGraphics g, int x0, int y0, int x1, int y1, int color, int dash, int gap) {
        int dx = x1 - x0, dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        if (len < 1) return;
        double ux = dx / len, uy = dy / len;
        double pos = 0;
        boolean on = true;
        while (pos < len) {
            double seg = on ? dash : gap;
            double end = Math.min(len, pos + seg);
            if (on) {
                int ax = (int) (x0 + ux * pos);
                int ay = (int) (y0 + uy * pos);
                int bx = (int) (x0 + ux * end);
                int by = (int) (y0 + uy * end);
                drawLine(g, ax, ay, bx, by, color);
            }
            pos = end;
            on = !on;
        }
    }

    public static void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        if (x0 == x1) {
            int ya = Math.min(y0, y1);
            int yb = Math.max(y0, y1);
            g.fill(x0, ya, x0 + 1, yb + 1, color);
            return;
        }
        if (y0 == y1) {
            int xa = Math.min(x0, x1);
            int xb = Math.max(x0, x1);
            g.fill(xa, y0, xb + 1, y0 + 1, color);
            return;
        }
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        while (true) {
            g.fill(x0, y0, x0 + 1, y0 + 1, color);
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x0 += sx; }
            if (e2 < dx) { err += dx; y0 += sy; }
        }
    }

    public static void drawBrassPlate(GuiGraphics g, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xE0121C28, 0xE0081018);
        drawBorder(g, x, y, w, h, C_NAVY_EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x66C4A35A);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x332A4A68);
        g.fill(x + 1, y + 1, x + 2, y + h - 1, 0x44C4A35A);
        g.fill(x + 3, y + 3, x + 6, y + 4, C_BRASS);
        g.fill(x + w - 6, y + 3, x + w - 3, y + 4, C_BRASS);
    }

    public static void drawStamp(GuiGraphics g, Font font, int cx, int cy, String text, int color, float rotDeg) {
        int tw = font.width(text);
        int w = tw + 16;
        int h = 16;
        int x = cx - w / 2;
        int y = cy - h / 2;
        int bg = (0x55 << 24) | (color & 0xFFFFFF);
        g.fill(x, y, x + w, y + h, bg);
        drawBorder(g, x - 1, y - 1, w + 2, h + 2, color);
        drawBorder(g, x + 1, y + 1, w - 2, h - 2, (0x80 << 24) | (color & 0xFFFFFF));
        g.drawString(font, text, x + 8, y + 4, color, false);
        // decorative corners to read as a wax stamp
        g.fill(x, y, x + 3, y + 1, color);
        g.fill(x + w - 3, y + h - 1, x + w, y + h, color);
    }

    public static void drawLockGlyph(GuiGraphics g, int cx, int cy, int color) {
        g.fill(cx - 3, cy - 1, cx + 4, cy + 5, color);
        g.fill(cx - 2, cy - 4, cx + 3, cy - 1, 0x00000000);
        drawBorder(g, cx - 3, cy - 5, 7, 5, color);
        g.fill(cx, cy + 1, cx + 1, cy + 3, 0xFF111111);
    }

    public static void drawSweepScan(GuiGraphics g, int x, int y, int w, int h, int color) {
        long t = System.currentTimeMillis();
        int pos = (int) ((t / 12) % Math.max(8, w - 4));
        int a = (int) (0x18 + 0x28 * (0.5 + 0.5 * Math.sin(t / 280.0))) << 24;
        g.fill(x + 2 + pos, y + 2, x + 4 + pos, y + h - 2, a | (color & 0xFFFFFF));
        g.fill(x + 1 + pos, y + 2, x + 2 + pos, y + h - 2, 0x44FFFFFF);
        for (int i = 10; i < w; i += 14) {
            g.fill(x + i, y + 3, x + i + 1, y + h - 3, 0x103CFF6A);
        }
    }

    public static void drawTechNode(GuiGraphics g, Font font, int x, int y, int w, int h,
                                   boolean selected, boolean locked, boolean owned, boolean building) {
        int bg = selected ? 0xE0182838 : 0xE00C141C;
        g.fill(x, y, x + w, y + h, bg);
        int edge = selected ? C_BRASS_HI : (owned ? C_GREEN : (locked ? 0xFF3A3040 : C_NAVY_EDGE));
        drawBorder(g, x, y, w, h, edge);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, selected ? 0x66C4A35A : 0x223CFF6A);
        if (building) {
            float p = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 280.0);
            int a = ((int) (0x20 + 0x40 * p)) << 24;
            g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, a | 0xC4A35A);
        }
        if (locked) {
            g.fill(x, y, x + w, y + h, 0x66000000);
        }
    }

    public static void drawTnoGrid(GuiGraphics g, int x, int y, int w, int h) {
        drawTnoGrid(g, x, y, w, h, 0, 0);
    }

    public static void drawTnoGrid(GuiGraphics g, int x, int y, int w, int h, int panX, int panY) {
        if (w <= 2 || h <= 2) return;
        g.fill(x, y, x + w, y + h, 0xE0051008);
        int step = 10;
        int x0 = x + Math.floorMod(-panX, step);
        int y0 = y + Math.floorMod(-panY, step);
        for (int gx = x0; gx < x + w - 1; gx += step) {
            if (gx > x) g.fill(gx, y + 2, gx + 1, y + h - 2, 0x123CFF6A);
        }
        for (int gy = y0; gy < y + h - 1; gy += step) {
            if (gy > y) g.fill(x + 2, gy, x + w - 2, gy + 1, 0x0A3CFF6A);
        }
        drawBorder(g, x, y, w, h, 0x663CFF6A);
    }

    public static void drawOrthoLink(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
        int mx = x1 + (x2 - x1) / 2;
        hLine(g, x1, mx, y1, color);
        vLine(g, mx, y1, y2, color);
        hLine(g, mx, x2, y2, color);
    }

    private static void hLine(GuiGraphics g, int x1, int x2, int y, int color) {
        int a = Math.min(x1, x2);
        int b = Math.max(x1, x2);
        g.fill(a, y, b + 1, y + 1, color);
        g.fill(a, y - 1, b + 1, y, (0x40 << 24) | (color & 0xFFFFFF));
    }

    private static void vLine(GuiGraphics g, int x, int y1, int y2, int color) {
        int a = Math.min(y1, y2);
        int b = Math.max(y1, y2);
        g.fill(x, a, x + 1, b + 1, color);
        g.fill(x - 1, a, x, b + 1, (0x40 << 24) | (color & 0xFFFFFF));
    }

    public static void drawTnoNode(GuiGraphics g, int x, int y, int w, int h,
                                  boolean selected, boolean locked, boolean owned, boolean building,
                                  float progress) {
        int bg = selected ? 0xF01A3820 : 0xF008140C;
        if (selected) {
            g.fill(x - 3, y - 3, x + w + 3, y + h + 3, 0x443CFF6A);
            g.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0x663CFF6A);
        }
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, selected ? 0xAA3CFF6A : 0x22000000);
        g.fill(x, y, x + w, y + h, bg);
        int edge = selected ? C_ACCENT : (owned ? C_GREEN : (locked ? C_TNO_LOCK : C_TNO));
        drawBorder(g, x, y, w, h, edge);
        drawCornerBrackets(g, x, y, w, h, C_ACCENT, Math.min(8, Math.max(4, w / 8)));
        g.fill(x + 1, y + 1, x + w - 1, y + 2, selected ? 0xAA3CFF6A : 0x553CFF6A);
        g.fill(x + 2, y + 2, x + 3, y + h - 2, 0x33FFFFFF);
        if (building && progress > 0f) {
            int bw = Math.max(2, (int) ((w - 4) * Mth.clamp(progress, 0f, 1f)));
            g.fill(x + 2, y + h - 4, x + 2 + bw, y + h - 2, C_GREEN);
        } else if (building) {
            float p = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 280.0);
            int a = ((int) (0x20 + 0x40 * p)) << 24;
            g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, a | 0x3CFF6A);
        }
        if (owned) {
            g.fill(x + w - 9, y + 2, x + w - 3, y + 8, C_GREEN);
            g.fill(x + w - 8, y + 3, x + w - 4, y + 7, 0xFF04100A);
            g.fill(x + w - 7, y + 5, x + w - 6, y + 7, C_GREEN);
            g.fill(x + w - 6, y + 4, x + w - 5, y + 6, C_GREEN);
        }
        if (locked) {
            g.fill(x, y, x + w, y + h, 0x88000000);
        }
    }

    public static void drawTnoTooltip(GuiGraphics g, Font font, int mx, int my, int screenW, int screenH,
                                     String title, String[] body, String media) {
        if (title == null) title = "";
        int pad = 6;
        int videoW = 140;
        int videoH = 72;
        int w = Math.max(videoW + 12, font.width(title) + 12);
        int lines = 1;
        if (body != null) {
            for (String s : body) {
                if (s == null || s.isEmpty()) continue;
                w = Math.max(w, font.width(s) + 12);
                lines++;
            }
        }
        w = Math.min(Math.max(w, 160), 280);
        int h = pad * 2 + lines * 10 + 8 + videoH;
        int x = mx + 14;
        int y = my + 10;
        if (x + w > screenW - 4) x = mx - w - 8;
        if (y + h > screenH - 4) y = my - h - 8;
        if (x < 2) x = 2;
        if (y < 2) y = 2;
        g.fill(x, y, x + w, y + h, 0xF008140C);
        drawBorder(g, x, y, w, h, C_TNO);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x663CFF6A);
        g.drawString(font, title, x + pad, y + pad, C_TNO, false);
        int ty = y + pad + 12;
        if (body != null) {
            for (String s : body) {
                if (s == null || s.isEmpty()) continue;
                g.drawString(font, s, x + pad, ty, C_TEXT, false);
                ty += 10;
            }
        }
        drawTnoVideoSlot(g, font, x + (w - videoW) / 2, y + h - videoH - pad, videoW, videoH, media);
    }

    public static void drawTnoVideoSlot(GuiGraphics g, Font font, int x, int y, int w, int h, String media) {
        g.fillGradient(x, y, x + w, y + h, 0xCC04100A, 0xEE020806);
        drawBorder(g, x, y, w, h, C_ACCENT);
        drawCornerBrackets(g, x, y, w, h, C_ACCENT, 6);
        drawScanlines(g, x + 2, y + 2, w - 4, h - 4);
        g.drawCenteredString(font, "演示视频", x + w / 2, y + h / 2 - 10, C_ACCENT);
        String sub = media == null || media.isBlank() ? "VIDEO SLOT" : media;
        g.drawCenteredString(font, sub, x + w / 2, y + h / 2 + 2, C_MUTED);
        g.fill(x + w / 2 - 6, y + 8, x + w / 2 + 8, y + 22, 0x553CFF6A);
        g.fill(x + w / 2 - 3, y + 11, x + w / 2 - 2, y + 19, C_ACCENT);
        g.fill(x + w / 2 - 2, y + 12, x + w / 2 + 4, y + 18, C_ACCENT);
    }

    /** HOI4-style equipment node: olive metal frame, title sits above. */
    public static void drawHoiNode(GuiGraphics g, int x, int y, int w, int h,
                                  boolean selected, boolean locked, boolean owned, boolean building) {
        int bg = selected ? 0xE0283020 : 0xE0121610;
        g.fill(x, y, x + w, y + h, bg);
        int edge = selected ? 0xFFD4C078 : (owned ? C_GREEN : (locked ? 0xFF3A3040 : 0xFF6A7A48));
        drawBorder(g, x, y, w, h, edge);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, selected ? 0x88C8B070 : 0x334A5A38);
        g.fill(x + 2, y + 2, x + 3, y + h - 2, 0x22FFFFFF);
        g.fill(x + w - 3, y + 2, x + w - 2, y + h - 2, 0x33000000);
        if (building) {
            float p = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 280.0);
            int a = ((int) (0x20 + 0x40 * p)) << 24;
            g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, a | 0xC4A35A);
        }
        if (locked) {
            g.fill(x, y, x + w, y + h, 0x66000000);
        }
    }

    public static void drawHoiTooltip(GuiGraphics g, Font font, int mx, int my, int screenW, int screenH,
                                     String title, String[] body) {
        if (title == null) title = "";
        int pad = 6;
        int w = font.width(title) + 12;
        int lines = 1;
        if (body != null) {
            for (String s : body) {
                if (s == null || s.isEmpty()) continue;
                w = Math.max(w, font.width(s) + 12);
                lines++;
            }
        }
        w = Math.min(Math.max(w, 120), 240);
        int h = pad * 2 + lines * 10 + 4;
        int x = mx + 14;
        int y = my + 10;
        if (x + w > screenW - 4) x = mx - w - 8;
        if (y + h > screenH - 4) y = my - h - 8;
        if (x < 2) x = 2;
        if (y < 2) y = 2;
        g.fill(x, y, x + w, y + h, 0xF010140E);
        drawBorder(g, x, y, w, h, 0xFFC8B070);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x88C8B070);
        g.drawString(font, title, x + pad, y + pad, 0xFFE8D5A0, false);
        int ty = y + pad + 12;
        if (body != null) {
            for (String s : body) {
                if (s == null || s.isEmpty()) continue;
                g.drawString(font, s, x + pad, ty, C_TEXT, false);
                ty += 10;
            }
        }
    }

    public static class StyledButton extends Button {
        public StyledButton(int x, int y, int w, int h, Component msg, OnPress onPress) {
            super(x, y, w, h, msg, onPress, DEFAULT_NARRATION);
        }

        protected boolean isSelected() {
            return false;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            if (!this.visible) return;
            boolean hovered = this.isHoveredOrFocused();
            boolean selected = isSelected();
            int col;
            int border;
            if (!this.active) {
                col = C_BTN_DISABLED;
                border = 0xFF3A3A44;
            } else if (selected) {
                col = C_BTN_SELECTED;
                border = C_ACCENT;
            } else if (hovered) {
                col = C_BTN_HOVER;
                border = C_ACCENT;
            } else {
                col = C_BTN;
                border = C_BORDER;
            }
            drawRoundedRect(g, this.getX(), this.getY(), this.getWidth(), this.getHeight(), col, border);
            if (selected) {
                g.fill(this.getX() + 2, this.getY() + this.getHeight() - 3,
                        this.getX() + this.getWidth() - 2, this.getY() + this.getHeight() - 1, C_ACCENT);
                g.fill(this.getX() + 1, this.getY() + 1,
                        this.getX() + this.getWidth() - 1, this.getY() + 2, 0x443CFF6A);
            }
            if (this.active && hovered) {
                g.fill(this.getX() + 1, this.getY() + 1,
                        this.getX() + this.getWidth() - 1, this.getY() + 2, 0x44FFFFFF);
                // ????
                drawBorder(g, this.getX() - 1, this.getY() - 1,
                        this.getWidth() + 2, this.getHeight() + 2, 0x333CFF6A);
            }
            int textColor = !this.active ? 0xFF666666 : (selected || hovered ? 0xFFFFFFFF : C_TEXT);
            g.drawCenteredString(Minecraft.getInstance().font, this.getMessage(),
                    this.getX() + this.getWidth() / 2,
                    this.getY() + (this.getHeight() - 8) / 2,
                    textColor);
        }
    }

    public static class SelectableButton extends StyledButton {
        private final java.util.function.BooleanSupplier selectedSupplier;

        public SelectableButton(int x, int y, int w, int h, Component msg, OnPress onPress,
                                java.util.function.BooleanSupplier selectedSupplier) {
            super(x, y, w, h, msg, onPress);
            this.selectedSupplier = selectedSupplier;
        }

        @Override
        protected boolean isSelected() {
            return selectedSupplier != null && selectedSupplier.getAsBoolean();
        }
    }

    /** 战斗机 DDI 软键：直角、顶高光、选中实心磷光、按下 100ms 反相。 */
    public static class DdiSoftKey extends StyledButton {
        private final java.util.function.BooleanSupplier selectedSupplier;
        private long invertUntil;

        public DdiSoftKey(int x, int y, int w, int h, Component msg, OnPress onPress) {
            this(x, y, w, h, msg, onPress, null);
        }

        public DdiSoftKey(int x, int y, int w, int h, Component msg, OnPress onPress,
                          java.util.function.BooleanSupplier selectedSupplier) {
            super(x, y, w, h, msg, btn -> {
                if (btn instanceof DdiSoftKey ddi) ddi.invertUntil = System.currentTimeMillis() + 100L;
                onPress.onPress(btn);
            });
            this.selectedSupplier = selectedSupplier;
        }

        @Override
        protected boolean isSelected() {
            return selectedSupplier != null && selectedSupplier.getAsBoolean();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            if (!this.visible) return;
            boolean hovered = this.isHoveredOrFocused();
            boolean selected = isSelected();
            boolean invert = System.currentTimeMillis() < invertUntil;
            int x = this.getX(), y = this.getY(), w = this.getWidth(), h = this.getHeight();
            int fill;
            int border;
            int textCol;
            if (!this.active) {
                fill = C_BTN_DISABLED;
                border = 0xFF3A3A44;
                textCol = 0xFF666666;
            } else if (invert) {
                fill = C_ACCENT;
                border = 0xFFFFFFFF;
                textCol = 0xFF020604;
            } else if (selected) {
                fill = 0xFF145828;
                border = C_ACCENT;
                textCol = 0xFFFFFFFF;
            } else if (hovered) {
                fill = C_BTN_HOVER;
                border = C_ACCENT;
                textCol = 0xFFFFFFFF;
            } else {
                fill = 0xFF08140C;
                border = 0xFF3A7050;
                textCol = C_TEXT;
            }
            g.fill(x, y, x + w, y + h, fill);
            g.fill(x, y, x + w, y + 1, invert || selected ? 0x88FFFFFF : 0x553CFF6A);
            g.fill(x, y, x + 1, y + h, border);
            g.fill(x + w - 1, y, x + w, y + h, border);
            g.fill(x, y + h - 1, x + w, y + h, border);
            g.fill(x, y, x + w, y + 1, border);
            if (selected && !invert) {
                g.fill(x + 2, y + h - 3, x + w - 2, y + h - 1, C_ACCENT);
            }
            g.drawCenteredString(Minecraft.getInstance().font, this.getMessage(),
                    x + w / 2, y + (h - 8) / 2, textCol);
        }
    }

    public static class PrimaryButton extends StyledButton {
        public PrimaryButton(int x, int y, int w, int h, Component msg, OnPress onPress) {
            super(x, y, w, h, msg, onPress);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            if (!this.visible) return;
            boolean hovered = this.isHoveredOrFocused();
            int col = !this.active ? C_BTN_DISABLED : (hovered ? 0xFF144828 : 0xFF0A2818);
            int border = this.active ? C_ACCENT : 0xFF444444;
            drawRoundedRect(g, this.getX(), this.getY(), this.getWidth(), this.getHeight(), col, border);
            if (this.active) {
                g.fill(this.getX() + 1, this.getY() + 1,
                        this.getX() + this.getWidth() - 1, this.getY() + 2, 0x553CFF6A);
                float p = pulse01();
                int a = (int) (0x20 + 0x30 * p) << 24;
                drawBorder(g, this.getX() - 1, this.getY() - 1,
                        this.getWidth() + 2, this.getHeight() + 2, a | 0x3CFF6A);
            }
            int textColor = this.active ? (hovered ? 0xFFFFFFFF : C_ACCENT) : 0xFF666666;
            g.drawCenteredString(Minecraft.getInstance().font, this.getMessage(),
                    this.getX() + this.getWidth() / 2,
                    this.getY() + (this.getHeight() - 8) / 2,
                    textColor);
        }
    }

    public static int letterboxH(int screenH) {
        return Math.max(16, screenH / 18);
    }

    public static void drawLetterbox(GuiGraphics g, int screenW, int screenH) {
        int bar = letterboxH(screenH);
        g.fill(0, 0, screenW, bar, 0xF4010604);
        g.fill(0, screenH - bar, screenW, screenH, 0xF4010604);
        float p = pulse01();
        int line = ((0x70 + (int) (0x60 * p)) << 24) | 0x3CFF6A;
        g.fill(0, bar - 2, screenW, bar, line);
        g.fill(0, screenH - bar, screenW, screenH - bar + 2, 0x663CFF6A);
        for (int tx = 10; tx < screenW - 8; tx += 28) {
            g.fill(tx, bar - 5, tx + 10, bar - 3, 0x553CFF6A);
            g.fill(tx, screenH - bar + 3, tx + 10, screenH - bar + 5, 0x443CFF6A);
        }
        g.fill(8, 4, 22, 6, C_ACCENT);
        g.fill(screenW - 22, 4, screenW - 8, 6, C_ACCENT);
        g.fill(8, screenH - 6, 22, screenH - 4, C_ACCENT);
        g.fill(screenW - 22, screenH - 6, screenW - 8, screenH - 4, C_ACCENT);
    }

    public static void drawCinematicFrame(GuiGraphics g, int screenW, int screenH) {
        int m = letterboxH(screenH);
        drawCornerBrackets(g, 6, m + 4, screenW - 12, screenH - 2 * m - 8, C_ACCENT, 26);
        drawCornerBrackets(g, 12, m + 10, screenW - 24, screenH - 2 * m - 20, 0x553CFF6A, 12);
        int midY = screenH / 2;
        g.fill(6, midY - 22, 8, midY + 22, 0x773CFF6A);
        g.fill(screenW - 8, midY - 22, screenW - 6, midY + 22, 0x773CFF6A);
        g.fill(midY > 0 ? screenW / 2 - 18 : 0, m + 4, screenW / 2 + 18, m + 6, 0x553CFF6A);
    }

    public static void drawHexWash(GuiGraphics g, int x, int y, int w, int h) {
        for (int gy = y + 10; gy < y + h - 4; gy += 26) {
            int ox = ((gy / 26) & 1) == 0 ? 0 : 13;
            for (int gx = x + ox + 8; gx < x + w - 8; gx += 26) {
                g.fill(gx + 3, gy, gx + 5, gy + 1, 0x153CFF6A);
                g.fill(gx + 2, gy + 1, gx + 6, gy + 2, 0x0C3CFF6A);
                g.fill(gx + 3, gy + 2, gx + 5, gy + 3, 0x153CFF6A);
            }
        }
    }

    public static void drawPortraitBloom(GuiGraphics g, int x, int y, int w, int h) {
        int cx = x + w * 2 / 5;
        g.fillGradient(cx - w / 5, y + h / 7, cx + w / 3, y + h, 0x3A3CFF6A, 0x00000000);
        g.fillGradient(x + w / 10, y + h / 4, x + w * 3 / 4, y + h, 0x183CFF6A, 0x00000000);
        g.fill(x + 8, y + h / 5, x + 11, y + h - 22, 0x773CFF6A);
        g.fillGradient(x, y + h - 120, x + w, y + h, 0x00000000, 0x993CFF6A);
        int fy = y + h - 16;
        g.fill(x + w / 6, fy, x + w * 5 / 6, fy + 5, 0x553CFF6A);
        g.fill(x + w / 4, fy + 2, x + w * 3 / 4, fy + 8, 0x883CFF6A);
        g.fill(x + w / 3, fy + 6, x + w * 2 / 3, fy + 11, 0x443CFF6A);
    }

    public static void drawNameplate(GuiGraphics g, Font font, int x, int y, String zh, String en) {
        int zw = font.width(zh);
        int ew = font.width(en);
        int w = Math.max(zw, ew) + 28;
        int h = 28;
        g.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x66000000);
        g.fill(x, y, x + w, y + h, 0xF004120A);
        drawBorder(g, x, y, w, h, C_ACCENT);
        drawCornerBrackets(g, x, y, w, h, C_ACCENT, 6);
        g.fill(x + 1, y + 1, x + 4, y + h - 1, C_ACCENT);
        g.drawString(font, zh, x + 10, y + 5, C_ACCENT, false);
        g.drawString(font, en, x + 10, y + 15, C_MUTED, false);
    }

    public static void drawBriefingStrip(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        String channel, String research, String factory) {
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x66000000);
        g.fillGradient(x, y, x + w, y + h, 0xF0081A10, 0xF0020806);
        drawBorder(g, x, y, w, h, C_ACCENT);
        drawCornerBrackets(g, x, y, w, h, C_ACCENT, 10);
        g.fill(x + 1, y + 1, x + w - 1, y + 22, 0x4418A040);
        float p = pulse01();
        int led = ((0x90 + (int) (0x6F * p)) << 24) | 0x3CFF6A;
        g.fill(x + 8, y + 7, x + 16, y + 15, led);
        g.drawString(font, "CHANNEL 07", x + 22, y + 5, C_MUTED, false);
        g.drawString(font, "LINK", x + 22, y + 14, C_ACCENT, false);
        g.fill(x + 8, y + 22, x + w - 8, y + 23, 0x663CFF6A);
        drawScanlines(g, x + 2, y + 24, w - 4, h - 28);
        int row = y + 30;
        briefingRow(g, font, x, row, w, "频道", channel == null ? "—" : channel);
        briefingRow(g, font, x, row + 28, w, "研究", research == null ? "待机" : research);
        briefingRow(g, font, x, row + 56, w, "工厂", factory == null ? "0/3 运转" : factory);
        int sweep = (int) ((System.currentTimeMillis() / 16) % Math.max(10, w - 20));
        g.fill(x + 8, y + h - 5, x + w - 8, y + h - 4, 0x223CFF6A);
        g.fill(x + 8 + sweep, y + h - 6, x + 22 + sweep, y + h - 3, 0xAA3CFF6A);
    }

    private static void briefingRow(GuiGraphics g, Font font, int x, int y, int w, String label, String value) {
        g.fill(x + 8, y, x + w - 8, y + 24, 0x8804100A);
        g.fill(x + 8, y, x + 11, y + 24, C_ACCENT);
        g.drawString(font, label, x + 16, y + 3, C_MUTED, false);
        g.drawString(font, value, x + 16, y + 13, C_TEXT, false);
    }

    public static void drawRailColumn(GuiGraphics g, int x, int screenW, int screenH) {
        g.fillGradient(x, 0, screenW, screenH, 0x00000000, 0xE0020806);
        g.fill(x, 0, x + 2, screenH, 0x773CFF6A);
        g.fill(x + 2, 0, x + 3, screenH, 0x333CFF6A);
        for (int gy = 18; gy < screenH - 10; gy += 8) {
            g.fill(x + 8, gy, x + 20, gy + 1, 0x223CFF6A);
        }
        for (int gy = 64; gy < screenH - 36; gy += 54) {
            g.fill(x - 4, gy, x + 8, gy + 8, 0xAA3CFF6A);
            g.fill(x - 2, gy + 2, x + 6, gy + 6, 0xFF04100A);
            g.fill(x, gy + 3, x + 4, gy + 5, C_ACCENT);
        }
    }

    public static void drawHudTitle(GuiGraphics g, Font font, int x, int y, String en, String zh) {
        drawEpicTitle(g, font, x, y, en, zh);
    }

    public static void drawEpicTitle(GuiGraphics g, Font font, int x, int y, String en, String zh) {
        g.drawString(font, en, x, y, C_MUTED, false);
        g.pose().pushPose();
        g.pose().translate(x, y + 11, 0);
        g.pose().scale(1.7f, 1.7f, 1f);
        g.drawString(font, zh, 0, 0, C_ACCENT, false);
        g.pose().popPose();
        int zw = (int) (font.width(zh) * 1.7f);
        g.fill(x, y + 28, x + zw + 10, y + 30, 0xCC3CFF6A);
        g.fill(x + zw + 14, y + 29, x + zw + 132, y + 30, 0x443CFF6A);
        g.fill(x + zw + 132, y + 27, x + zw + 136, y + 32, C_ACCENT);
    }

    public static void drawClassStripe(GuiGraphics g, Font font, int x, int y, String text) {
        drawChip(g, font, text, x, y, C_ACCENT);
    }

    public static int drawResourceChip(GuiGraphics g, Font font, String label, String value, int right, int y) {
        return drawResourceChip(g, font, label, value, right, y, C_ACCENT);
    }

    public static int drawResourceChip(GuiGraphics g, Font font, String label, String value, int right, int y,
                                       int valueColor) {
        int lw = font.width(label);
        int vw = font.width(value);
        int w = lw + vw + 22;
        int h = 18;
        int x = right - w;
        g.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x66000000);
        g.fill(x, y, x + w, y + h, 0xF004120A);
        drawBorder(g, x, y, w, h, C_ACCENT);
        g.fill(x + 1, y + 1, x + 4, y + h - 1, C_ACCENT);
        g.fill(x + 4, y + 1, x + w - 1, y + 2, 0x553CFF6A);
        g.drawString(font, label, x + 8, y + 5, C_MUTED, false);
        g.drawString(font, value, x + 10 + lw, y + 5, valueColor, false);
        return w + 8;
    }

    public static void drawCommsPanel(GuiGraphics g, Font font, int x, int y, int w, int h,
                                     String line1, String line2) {
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x66000000);
        g.fillGradient(x, y, x + w, y + h, 0xF0081A10, 0xF0020806);
        drawBorder(g, x, y, w, h, C_ACCENT);
        drawCornerBrackets(g, x, y, w, h, C_ACCENT, 10);
        g.fill(x + 1, y + 1, x + w - 1, y + 18, 0x3318A040);
        float p = pulse01();
        int led = ((0x90 + (int) (0x6F * p)) << 24) | 0x3CFF6A;
        g.fill(x + 8, y + 6, x + 16, y + 14, led);
        drawChip(g, font, "VOICE", x + 20, y + 5, C_ACCENT);
        g.drawString(font, "CHANNEL 07  ·  LIVE", x + 72, y + 7, C_MUTED, false);
        g.drawString(font, line1, x + 10, y + 24, C_TEXT, false);
        g.drawString(font, line2, x + 10, y + 36, C_MUTED, false);
        int sweep = (int) ((System.currentTimeMillis() / 16) % Math.max(10, w - 20));
        g.fill(x + 8, y + h - 5, x + w - 8, y + h - 4, 0x223CFF6A);
        g.fill(x + 8 + sweep, y + h - 6, x + 22 + sweep, y + h - 3, 0xAA3CFF6A);
    }

    public static void drawEpicPanel(GuiGraphics g, int x, int y, int w, int h, String en, String zh, Font font) {
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x55000000);
        g.fill(x, y, x + w, y + h, 0xF005100A);
        drawBorder(g, x, y, w, h, C_ACCENT);
        drawCornerBrackets(g, x, y, w, h, C_ACCENT, 14);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, 0x4410A040);
        g.fill(x + 8, y + 19, x + w - 8, y + 21, 0x883CFF6A);
        if (font != null) {
            g.drawString(font, en, x + 12, y + 6, C_MUTED, false);
            int ew = font.width(en);
            g.drawString(font, zh, x + 16 + ew, y + 6, C_ACCENT, false);
        }
        drawScanlines(g, x + 2, y + 22, w - 4, h - 24);
    }

    public static void drawTechTrack(GuiGraphics g, int x, int y, int w) {
        g.fill(x, y - 2, x + w, y + 3, 0x333CFF6A);
        g.fill(x, y, x + w, y + 1, 0xBB3CFF6A);
        int step = Math.max(36, w / 7);
        for (int tx = x + 6; tx < x + w - 4; tx += step) {
            g.fill(tx, y - 4, tx + 2, y + 5, 0x993CFF6A);
        }
    }

    public static void drawProductionBay(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        boolean sel, int led, String title, String sub) {
        drawFactoryLine(g, font, x, y, w, h, sel, led, title, sub, -1f);
    }

    public static void drawItemWell(GuiGraphics g, int x, int y, int size, boolean glow) {
        g.fill(x, y, x + size, y + size, 0xFF05100A);
        drawBorder(g, x, y, size, size, glow ? C_AMBER : C_BORDER);
        g.fill(x + 1, y + 1, x + size - 1, y + 2, glow ? 0x883CFF6A : 0x223CFF6A);
        g.fill(x + 1, y + 1, x + 2, y + size - 1, glow ? 0x553CFF6A : 0x223CFF6A);
        if (glow) {
            float p = pulse01();
            int a = ((int) (0x18 + 0x28 * p)) << 24;
            g.fill(x - 1, y - 1, x + size + 1, y, a | 0x3CFF6A);
            g.fill(x - 1, y + size, x + size + 1, y + size + 1, a | 0x3CFF6A);
        }
    }

    public static void drawCraftArrow(GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean live) {
        int mid = y + h / 2;
        int shaft = live ? C_AMBER : C_MUTED;
        g.fill(x, mid - 1, x + w - 7, mid + 2, shaft);
        for (int i = 0; i < 7; i++) {
            g.fill(x + w - 8 + i, mid - 5 + i / 2, x + w - 7 + i, mid + 6 - i / 2, shaft);
        }
        if (label != null && !label.isEmpty() && font != null) {
            int tw = font.width(label);
            int lx = x + Math.max(2, (w - tw) / 2);
            g.fill(lx - 3, y + 1, lx + tw + 3, y + 12, 0xF008140C);
            drawBorder(g, lx - 3, y + 1, tw + 6, 11, live ? C_AMBER : C_BORDER);
            g.drawString(font, label, lx, y + 2, live ? C_AMBER : C_TEXT, false);
        }
        if (live && w > 16) {
            int shift = (int) ((System.currentTimeMillis() / 48) % Math.max(1, w - 12));
            g.fill(x + shift, mid - 2, x + shift + 10, mid + 3, 0xCC3CFF6A);
        }
    }

    public static void drawFactorySweep(GuiGraphics g, int x, int y, int w, int h) {
        if (w <= 8 || h <= 8) return;
        int phase = (int) ((System.currentTimeMillis() / 16) % Math.max(1, w + 90));
        int sx = x + phase - 50;
        int x1 = Math.max(x, sx);
        int x2 = Math.min(x + w, sx + 56);
        if (x2 > x1) g.fill(x1, y, x2, y + h, 0x0C3CFF6A);
    }

    public static void drawConveyor(GuiGraphics g, int x, int y, int w, int h, boolean moving) {
        if (w <= 2 || h <= 2) return;
        g.fill(x, y, x + w, y + h, 0xFF06100A);
        drawBorder(g, x, y, w, h, 0x553CFF6A);
        int shift = moving ? (int) ((System.currentTimeMillis() / 42) % 10) : 0;
        for (int i = -10 + shift; i < w; i += 10) {
            int a = x + Math.max(0, i);
            int b = x + Math.min(w, i + 4);
            if (b > a) g.fill(a, y + 1, b, y + h - 1, moving ? 0x553CFF6A : 0x223CFF6A);
        }
    }

    public static void drawFactoryCard(GuiGraphics g, int x, int y, int w, int h, boolean sel, boolean locked) {
        int bg = sel ? 0xF016341C : 0xE008140C;
        if (sel) {
            g.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0x333CFF6A);
        }
        g.fill(x, y, x + w, y + h, bg);
        drawBorder(g, x, y, w, h, sel ? C_ACCENT : C_BORDER);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, sel ? 0xAA3CFF6A : 0x223CFF6A);
        g.fill(x + 1, y + 1, x + 4, y + h - 1, sel ? C_ACCENT : C_ACCENT_DIM);
        if (sel) drawCornerBrackets(g, x, y, w, h, C_ACCENT, 5);
        if (locked) g.fill(x, y, x + w, y + h, 0x77000000);
    }

    public static void drawFactoryLine(GuiGraphics g, Font font, int x, int y, int w, int h,
                                      boolean sel, int led, String title, String sub, float progress) {
        int bg = sel ? 0xF0142818 : 0xE008140C;
        if (progress >= 0.999f) bg = 0xF0102814;
        else if (progress > 0f) bg = 0xF01A1408;
        g.fill(x, y, x + w, y + h, bg);
        drawBorder(g, x, y, w, h, sel ? C_ACCENT : (progress >= 0.999f ? C_GREEN : C_BORDER));
        if (sel || progress >= 0.999f) drawCornerBrackets(g, x, y, w, h, progress >= 0.999f ? C_GREEN : C_ACCENT, 6);
        float pulse = pulse01();
        int ledFill = led;
        if (progress > 0f && progress < 0.999f) {
            int a = 0x80 + (int) (0x7F * pulse);
            ledFill = (a << 24) | (led & 0x00FFFFFF);
        } else if (progress >= 0.999f) {
            int a = 0xA0 + (int) (0x5F * pulse);
            ledFill = (a << 24) | 0x3CFF6A;
        }
        g.fill(x + 3, y + 4, x + 7, y + h - 4, ledFill);
        drawItemWell(g, x + 10, y + Math.max(3, (h - 20) / 2 - (progress >= 0f ? 3 : 0)), 20,
                progress > 0f);
        int textX = x + 34;
        int textY = y + (progress >= 0f ? 3 : Math.max(3, (h - 8) / 2));
        g.drawString(font, title, textX, textY, C_TEXT, false);
        if (sub != null && !sub.isEmpty()) {
            int subX = x + w - 8 - font.width(sub);
            if (subX > textX + font.width(title) + 8) {
                g.drawString(font, sub, subX, textY, progress >= 0.999f ? C_GREEN : C_MUTED, false);
            }
        }
        if (progress >= 0f) {
            int barX = x + 34;
            int barW = Math.max(24, w - 44);
            int barY = y + h - 11;
            drawConveyor(g, barX, barY - 4, barW, 3, progress > 0f && progress < 0.999f);
            drawProgressBar(g, barX, barY, barW, 7, progress >= 0.999f ? C_GREEN : C_AMBER, progress);
            if (progress > 0f && progress < 0.999f && h >= 40) {
                String pct = ((int) (Mth.clamp(progress, 0f, 1f) * 100)) + "%";
                g.drawString(font, pct, barX + barW - font.width(pct), barY - 10, C_AMBER, false);
            }
        }
    }

    public static int qtyFromBar(double mx, int barX, int barW, int max) {
        if (barW <= 1) return 1;
        float t = (float) ((mx - barX) / (double) barW);
        int q = 1 + Math.round(Mth.clamp(t, 0f, 1f) * (max - 1));
        return Mth.clamp(q, 1, max);
    }

    public static int[] drawQtySlider(GuiGraphics g, Font font, int x, int y, int w, int qty, int max, boolean hot) {
        qty = Mth.clamp(qty, 1, Math.max(1, max));
        g.drawString(font, "数量", x, y, C_MUTED, false);
        String n = "×" + qty;
        g.drawString(font, n, x + w - font.width(n), y, hot ? C_ACCENT : C_AMBER, false);
        int barX = x + 28;
        int barW = Math.max(24, w - 28 - font.width(n) - 6);
        int barY = y + 11;
        g.fill(barX, barY, barX + barW, barY + 7, 0xFF06100A);
        drawBorder(g, barX, barY, barW, 7, hot ? C_ACCENT : C_BORDER);
        float t = (qty - 1) / (float) Math.max(1, max - 1);
        int fill = Math.max(2, (int) (t * (barW - 2)));
        g.fill(barX + 1, barY + 1, barX + 1 + fill, barY + 6, hot ? C_ACCENT : C_AMBER);
        int knob = barX + Mth.clamp(fill - 2, 0, barW - 6);
        g.fill(knob, barY - 1, knob + 6, barY + 8, 0xFFE8D5A0);
        g.fill(knob + 1, barY, knob + 5, barY + 7, hot ? C_ACCENT : C_AMBER);
        return new int[]{barX, barW, barY};
    }

    /** 明日方舟主界面同款：右斜平行四边形。slant 为底边相对顶边的右移。 */
    public static void fillParallelogram(GuiGraphics g, int x, int y, int w, int h, int slant, int color) {
        if (w <= 0 || h <= 0) return;
        int den = Math.max(1, h - 1);
        for (int row = 0; row < h; row++) {
            int s = (row * slant) / den;
            g.fill(x + s, y + row, x + s + w, y + row + 1, color);
        }
    }

    public static void outlineParallelogram(GuiGraphics g, int x, int y, int w, int h, int slant, int color) {
        if (w <= 0 || h <= 0) return;
        int den = Math.max(1, h - 1);
        for (int row = 0; row < h; row++) {
            int s = (row * slant) / den;
            g.fill(x + s, y + row, x + s + 2, y + row + 1, color);
            g.fill(x + s + w - 2, y + row, x + s + w, y + row + 1, color);
        }
        g.fill(x, y, x + w, y + 2, color);
        g.fill(x + slant, y + h - 2, x + slant + w, y + h, color);
    }

    /** Broker lineart: linear, no mipmaps. 1200×1600 stays sharp; do not dilate in the PNG. */
    public static void blitBroker(GuiGraphics g, String id, int x, int y, int w, int h, float a) {
        if (a <= 0.01f || w <= 0 || h <= 0) return;
        ResourceLocation tex = GalPortraits.tex(id);
        AbstractTexture at = Minecraft.getInstance().getTextureManager().getTexture(tex);
        at.setFilter(true, false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1f, 1f, 1f, Mth.clamp(a, 0f, 1f));
        g.blit(tex, x, y, w, h, 0f, 0f,
                GalPortraits.TEX_W, GalPortraits.TEX_H, GalPortraits.TEX_W, GalPortraits.TEX_H);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    public static boolean hitParallelogram(double mx, double my, int x, int y, int w, int h, int slant) {
        if (my < y || my >= y + h) return false;
        int den = Math.max(1, h - 1);
        int s = ((int) my - y) * slant / den;
        return mx >= x + s && mx < x + s + w;
    }

    /** 大厅右侧跳转键：平行四边形 + 英文副标题。 */
    public static class LobbySlantButton extends Button {
        private final String subtitle;
        private final String badge;
        private final boolean primary;
        private final java.util.function.BooleanSupplier selectedSupplier;
        private final int bodyW;
        private final int slant;

        public LobbySlantButton(int x, int y, int w, int h, Component title, String subtitle,
                                boolean primary, java.util.function.BooleanSupplier selected,
                                OnPress onPress) {
            this(x, y, w, h, title, subtitle, primary, selected, "", onPress);
        }

        public LobbySlantButton(int x, int y, int w, int h, Component title, String subtitle,
                                boolean primary, java.util.function.BooleanSupplier selected,
                                String badge, OnPress onPress) {
            super(x, y, w + Math.max(8, h / 3), h, title, onPress, DEFAULT_NARRATION);
            this.bodyW = w;
            this.slant = Math.max(10, h / 3);
            this.subtitle = subtitle == null ? "" : subtitle;
            this.badge = badge == null ? "" : badge;
            this.primary = primary;
            this.selectedSupplier = selected;
        }

        private boolean selected() {
            return selectedSupplier != null && selectedSupplier.getAsBoolean();
        }

        @Override
        public boolean isMouseOver(double mx, double my) {
            return this.visible && this.active
                    && hitParallelogram(mx, my, this.getX(), this.getY(), bodyW, this.getHeight(), slant);
        }

        @Override
        protected boolean clicked(double mx, double my) {
            return isMouseOver(mx, my);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            if (!this.visible) return;
            int x = this.getX();
            int y = this.getY();
            int h = this.getHeight();
            boolean hovered = isMouseOver(mx, my) || this.isFocused();
            boolean sel = selected();
            boolean solid = this.active && (sel || (primary && hovered) || primary);
            int fill;
            int edge;
            int titleCol;
            if (!this.active) {
                fill = 0xAA101410;
                edge = 0xFF3A3A44;
                titleCol = 0xFF666666;
            } else if (sel || (primary && hovered)) {
                fill = 0xF022A040;
                edge = C_AMBER;
                titleCol = 0xFFFFFFFF;
            } else if (primary) {
                fill = 0xF0185828;
                edge = C_ACCENT;
                titleCol = 0xFFFFFFFF;
            } else if (hovered) {
                fill = 0xE0183020;
                edge = C_ACCENT;
                titleCol = 0xFFFFFFFF;
            } else {
                fill = 0xC006120C;
                edge = C_BORDER;
                titleCol = C_TEXT;
            }
            fillParallelogram(g, x + 4, y + 4, bodyW, h, slant, 0x99000000);
            fillParallelogram(g, x, y, bodyW, h, slant, fill);
            int den = Math.max(1, h - 1);
            for (int row = 0; row < Math.min(4, h); row++) {
                int s = (row * slant) / den;
                g.fill(x + s + 3, y + row, x + s + bodyW - 3, y + row + 1, 0x553CFF6A);
            }
            for (int row = Math.max(0, h - 4); row < h; row++) {
                int s = (row * slant) / den;
                g.fill(x + s + 2, y + row, x + s + bodyW - 2, y + row + 1, 0x66000000);
            }
            outlineParallelogram(g, x, y, bodyW, h, slant, edge);
            outlineParallelogram(g, x + 1, y + 1, bodyW - 2, h - 2, slant, (0x70 << 24) | (edge & 0xFFFFFF));
            if (solid) {
                fillParallelogram(g, x, y, 8, h, slant, sel || (primary && hovered) ? C_AMBER : C_ACCENT);
            }
            if (hovered || sel || primary) {
                int sweep = (int) ((System.currentTimeMillis() / 12) % Math.max(4, h - 4));
                int s = (sweep * slant) / den;
                g.fill(x + s + 8, y + sweep, x + s + bodyW - 8, y + sweep + 2, 0x663CFF6A);
            }
            Font font = Minecraft.getInstance().font;
            int textLeft = x + slant / 2 + 12;
            int titleY = subtitle.isEmpty() || h < 30 ? y + (h - 8) / 2 : y + h / 2 - 11;
            if (!badge.isEmpty() && h >= 24) {
                g.drawString(font, badge, textLeft, titleY, C_MUTED, false);
                textLeft += font.width(badge) + 6;
            }
            if (subtitle.isEmpty() || h < 30) {
                g.drawString(font, this.getMessage(), textLeft, titleY, titleCol, false);
            } else {
                g.drawString(font, this.getMessage(), textLeft, y + h / 2 - 11, titleCol, false);
                g.drawString(font, subtitle, textLeft, y + h / 2 + 2, C_MUTED, false);
            }
        }
    }
}
