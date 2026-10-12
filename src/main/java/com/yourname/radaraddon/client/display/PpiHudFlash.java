package com.yourname.radaraddon.client.display;

/**
 * Short on-screen toast drawn into wall PPI canvases after click/scroll.
 */
public final class PpiHudFlash {

    private static String text;
    private static int color = 0xFFFFEE66;
    private static long untilMs;

    private PpiHudFlash() {}

    public static void flash(String msg) {
        flash(msg, 0xFFFFEE66);
    }

    public static void flash(String msg, int argb) {
        if (msg == null || msg.isEmpty()) return;
        // Strip Minecraft § formatting for pixel font
        text = msg.replaceAll("§.", "").trim();
        if (text.startsWith("已")) {
            // keep Chinese out of bitmap font — use short English keys from callers
        }
        color = argb;
        untilMs = System.currentTimeMillis() + 1600L;
    }

    /** Prefer ASCII-friendly short codes for the bitmap font. */
    public static void flashCode(String code, int argb) {
        text = code;
        color = argb;
        untilMs = System.currentTimeMillis() + 1600L;
    }

    public static void draw(PixelCanvas c, int pad, int scope) {
        if (text == null || c == null) return;
        long now = System.currentTimeMillis();
        if (now > untilMs) {
            text = null;
            return;
        }
        float life = (untilMs - now) / 1600f;
        int a = Math.max(0x40, (int) (0xE0 * life));
        int barH = PpiText.lineHeight() + 8;
        int y0 = pad + scope - barH - 2;
        int x0 = pad + 2;
        int x1 = pad + scope - 2;
        c.fill(x0, y0, x1, y0 + barH, (Math.min(0xCC, a) << 24) | 0x00081006);
        // accent rail
        c.fill(x0, y0, x0 + 3, y0 + barH, (a << 24) | (color & 0x00FFFFFF));
        int col = (0xFF << 24) | (color & 0x00FFFFFF);
        PpiText.draw(c, text, x0 + 8, y0 + 4, col);
    }
}
