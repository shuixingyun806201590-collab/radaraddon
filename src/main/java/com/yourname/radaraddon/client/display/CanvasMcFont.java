package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 把原版 Font（含中文 Unihex）栅格化到 {@link PixelCanvas}。
 * <p>
 * 优先走 CPU 路径读 Unihex / Bitmap 像素，避免墙屏重绘时 GL upload 失败导致整窗空白。
 */
public final class CanvasMcFont {

    private static final class GlyphMask {
        final int w;
        final int h;
        final int advance;
        final byte[] alpha;

        GlyphMask(int w, int h, int advance, byte[] alpha) {
            this.w = w;
            this.h = h;
            this.advance = advance;
            this.alpha = alpha;
        }
    }

    private static final Map<Integer, GlyphMask> CACHE = new ConcurrentHashMap<>();
    private static final GlyphMask EMPTY = new GlyphMask(0, 0, 4, new byte[0]);
    private static Method getFontSetMethod;
    private static boolean fontSetFailed;

    private CanvasMcFont() {}

    public static int lineHeight() {
        return 9;
    }

    public static int width(String text) {
        if (text == null || text.isEmpty()) return 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.font != null) return mc.font.width(text);
        return text.length() * 6;
    }

    public static String ellipsize(String text, int maxPx) {
        if (text == null || text.isEmpty()) return "";
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null) {
            return text.length() <= Math.max(1, maxPx / 6) ? text
                    : text.substring(0, Math.max(1, maxPx / 6)) + "…";
        }
        Font font = mc.font;
        if (font.width(text) <= maxPx) return text;
        return font.plainSubstrByWidth(text, Math.max(1, maxPx - font.width("…"))) + "…";
    }

    /** @return 是否画出了至少一个可见像素列 */
    public static boolean draw(PixelCanvas c, String text, int x, int y, int argb, int maxWidth) {
        if (c == null || text == null || text.isEmpty()) return false;
        String clipped = ellipsize(text, Math.max(8, maxWidth));
        int cx = x;
        int end = x + Math.max(0, maxWidth);
        boolean any = false;
        for (int i = 0; i < clipped.length(); ) {
            int cp = clipped.codePointAt(i);
            i += Character.charCount(cp);
            GlyphMask g = mask(cp);
            if (g.w <= 0) {
                cx += Math.max(4, g.advance);
                continue;
            }
            if (cx + g.w > end) break;
            blit(c, cx, y, g, argb);
            cx += Math.max(g.advance, g.w + 1);
            any = true;
        }
        return any;
    }

    private static void blit(PixelCanvas c, int x0, int y0, GlyphMask g, int argb) {
        if (g.w <= 0 || g.h <= 0) return;
        int baseA = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int gc = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        for (int py = 0; py < g.h; py++) {
            for (int px = 0; px < g.w; px++) {
                int a = g.alpha[py * g.w + px] & 0xFF;
                if (a < 20) continue;
                int outA = (a * baseA) / 255;
                if (outA < 16) continue;
                if (outA >= 240) c.set(x0 + px, y0 + py, argb);
                else c.blend(x0 + px, y0 + py, (outA << 24) | (r << 16) | (gc << 8) | b);
            }
        }
    }

    private static GlyphMask mask(int codepoint) {
        if (codepoint == ' ' || codepoint == '\t') return EMPTY;
        GlyphMask cached = CACHE.get(codepoint);
        if (cached != null) return cached;
        GlyphMask built = rasterize(codepoint);
        CACHE.put(codepoint, built);
        return built;
    }

    private static GlyphMask rasterize(int codepoint) {
        try {
            FontSet set = fontSet();
            if (set == null) return EMPTY;
            GlyphInfo info = set.getGlyphInfo(codepoint, false);
            if (info == null) return EMPTY;
            int advance = Math.max(1, Math.round(info.getAdvance()));
            String cn = info.getClass().getName();

            if (cn.contains("UnihexProvider")) {
                GlyphMask m = fromUnihex(info, advance);
                if (m != null && m.w > 0) return m;
            }
            if (cn.contains("BitmapProvider")) {
                GlyphMask m = fromBitmap(info, advance);
                if (m != null && m.w > 0) return m;
            }
            // 空格字形等
            return new GlyphMask(0, 0, advance, new byte[0]);
        } catch (Throwable t) {
            return EMPTY;
        }
    }

    /** Unihex：直接读 LineData 位图，不碰 GL。 */
    private static GlyphMask fromUnihex(GlyphInfo info, int advance) throws Exception {
        Method contentsM = info.getClass().getMethod("contents");
        Method leftM = info.getClass().getMethod("left");
        Method rightM = info.getClass().getMethod("right");
        Object contents = contentsM.invoke(info);
        int left = (int) leftM.invoke(info);
        int right = (int) rightM.invoke(info);
        if (right < left) return EMPTY;
        int srcW = right - left + 1;
        int srcH = 16;
        Method lineM = contents.getClass().getMethod("line", int.class);

        int dw = Math.max(1, (srcW + 1) / 2); // oversample≈2
        int dh = 8;
        byte[] alpha = new byte[dw * dh];
        for (int row = 0; row < srcH; row++) {
            int bits = (int) lineM.invoke(contents, row);
            int dy = row / 2;
            if (dy >= dh) continue;
            for (int col = left; col <= right; col++) {
                // unpackBitsToBytes：从 32-bit 左端对齐取位
                int shift = 31 - col;
                if (shift < 0 || shift > 31) continue;
                boolean on = ((bits >>> shift) & 1) != 0;
                if (!on) continue;
                int dx = (col - left) / 2;
                if (dx < 0 || dx >= dw) continue;
                int idx = dy * dw + dx;
                alpha[idx] = (byte) Math.max(alpha[idx] & 0xFF, 255);
            }
        }
        return new GlyphMask(dw, dh, Math.max(advance, dw + 1), alpha);
    }

    /** 默认 ASCII 位图字体：直接读 NativeImage。 */
    private static GlyphMask fromBitmap(GlyphInfo info, int advance) throws Exception {
        Method imageM = info.getClass().getMethod("image");
        Method widthM = info.getClass().getMethod("width");
        Method heightM = info.getClass().getMethod("height");
        Method oxM = info.getClass().getMethod("offsetX");
        Method oyM = info.getClass().getMethod("offsetY");
        NativeImage img = (NativeImage) imageM.invoke(info);
        if (img == null) return EMPTY;
        int w = (int) widthM.invoke(info);
        int h = (int) heightM.invoke(info);
        int ox = (int) oxM.invoke(info);
        int oy = (int) oyM.invoke(info);
        if (w <= 0 || h <= 0) return EMPTY;

        int dw = Math.max(1, w);
        int dh = Math.min(8, Math.max(1, h));
        byte[] alpha = new byte[dw * dh];
        for (int y = 0; y < dh; y++) {
            int sy = oy + Math.min(h - 1, (y * h) / dh);
            for (int x = 0; x < dw; x++) {
                int sx = ox + Math.min(w - 1, x);
                if (sx < 0 || sy < 0 || sx >= img.getWidth() || sy >= img.getHeight()) continue;
                int abgr = img.getPixelRGBA(sx, sy);
                int a = (abgr >>> 24) & 0xFF;
                if (a < 8) {
                    int r = abgr & 0xFF;
                    int g = (abgr >>> 8) & 0xFF;
                    int b = (abgr >>> 16) & 0xFF;
                    a = Math.max(r, Math.max(g, b));
                }
                alpha[y * dw + x] = (byte) a;
            }
        }
        return new GlyphMask(dw, dh, Math.max(advance, dw + 1), alpha);
    }

    private static FontSet fontSet() {
        if (fontSetFailed) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null) return null;
        try {
            if (getFontSetMethod == null) {
                getFontSetMethod = Font.class.getDeclaredMethod("getFontSet", ResourceLocation.class);
                getFontSetMethod.setAccessible(true);
            }
            return (FontSet) getFontSetMethod.invoke(mc.font, Style.DEFAULT_FONT);
        } catch (Throwable t) {
            fontSetFailed = true;
            return null;
        }
    }
}
