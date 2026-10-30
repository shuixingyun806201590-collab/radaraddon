package com.yourname.radaraddon.client.display;

/**
 * Shared PPI bitmap font. Scale 1 = 3×5, Scale 2 = 6×10 (readable on large wall screens).
 */
public final class PpiText {

    private static int currentScale = 1;

    private PpiText() {}

    /** 像素倍率（操作台 CRT 近看档 = 2，其余 1）；1 时画面与旧版逐像素相同。 */
    private static int zoom = 1;

    public static void setZoom(int z) {
        zoom = Math.max(1, Math.min(4, z));
    }

    public static int zoom() {
        return zoom;
    }

    public static void begin(PixelCanvas c) {
        currentScale = scaleFor((c == null ? 256 : c.size) / zoom) * zoom;
    }

    public static int scaleFor(int canvasSize) {
        // GUI / 大画布用 2×，避免近距缩放后 3×5 字糊成一团
        if (PpiDetail.isGui() || canvasSize >= 256) return 2;
        if (canvasSize >= 448) return 2;
        return 1;
    }

    public static int scale() {
        return currentScale;
    }

    public static int charAdvance() {
        return 3 * currentScale + currentScale; // glyph + gap
    }

    public static int lineHeight() {
        return 5 * currentScale;
    }

    public static int measure(String text) {
        if (text == null || text.isEmpty()) return 0;
        return text.length() * charAdvance() - currentScale;
    }

    public static void draw(PixelCanvas c, String text, int x, int y, int color) {
        draw(c, text, x, y, color, currentScale);
    }

    public static void drawCentered(PixelCanvas c, String text, int cx, int y, int color) {
        if (text == null) return;
        draw(c, text, cx - measure(text) / 2, y, color, currentScale);
    }

    public static void draw(PixelCanvas c, String text, int x, int y, int color, int scale) {
        if (c == null || text == null || text.isEmpty()) return;
        int s = Math.max(1, Math.min(3 * zoom, scale));
        int cx = x;
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toUpperCase(text.charAt(i));
            int[] g = glyph(ch);
            for (int row = 0; row < 5; row++) {
                int bits = g[row];
                for (int col = 0; col < 3; col++) {
                    if (((bits >> (2 - col)) & 1) == 0) continue;
                    int px = cx + col * s;
                    int py = y + row * s;
                    if (s == 1) {
                        c.set(px, py, color);
                    } else {
                        c.fill(px, py, px + s, py + s, color);
                    }
                }
            }
            cx += 3 * s + s;
        }
    }

    /** Tiny 1px labels for crowded blip tags (always scale 1). */
    public static void drawTiny(PixelCanvas c, String text, int x, int y, int color) {
        draw(c, text, x, y, color, zoom);
    }

    private static int[] glyph(char ch) {
        return switch (ch) {
            case 'A' -> new int[]{2, 5, 7, 5, 5};
            case 'B' -> new int[]{6, 5, 6, 5, 6};
            case 'C' -> new int[]{3, 4, 4, 4, 3};
            case 'D' -> new int[]{6, 5, 5, 5, 6};
            case 'E' -> new int[]{7, 4, 6, 4, 7};
            case 'F' -> new int[]{7, 4, 6, 4, 4};
            case 'G' -> new int[]{3, 4, 5, 5, 3};
            case 'H' -> new int[]{5, 5, 7, 5, 5};
            case 'I' -> new int[]{7, 2, 2, 2, 7};
            case 'J' -> new int[]{7, 1, 1, 5, 2};
            case 'K' -> new int[]{5, 5, 6, 5, 5};
            case 'L' -> new int[]{4, 4, 4, 4, 7};
            case 'M' -> new int[]{5, 7, 5, 5, 5};
            case 'N' -> new int[]{5, 7, 7, 5, 5};
            case 'O' -> new int[]{2, 5, 5, 5, 2};
            case 'P' -> new int[]{6, 5, 6, 4, 4};
            case 'Q' -> new int[]{2, 5, 5, 7, 2};
            case 'R' -> new int[]{6, 5, 6, 5, 5};
            case 'S' -> new int[]{3, 4, 2, 1, 6};
            case 'T' -> new int[]{7, 2, 2, 2, 2};
            case 'U' -> new int[]{5, 5, 5, 5, 7};
            case 'V' -> new int[]{5, 5, 5, 5, 2};
            case 'W' -> new int[]{5, 5, 5, 7, 5};
            case 'X' -> new int[]{5, 5, 2, 5, 5};
            case 'Y' -> new int[]{5, 5, 2, 2, 2};
            case 'Z' -> new int[]{7, 1, 2, 4, 7};
            case '0' -> new int[]{7, 5, 5, 5, 7};
            case '1' -> new int[]{2, 6, 2, 2, 7};
            case '2' -> new int[]{7, 1, 7, 4, 7};
            case '3' -> new int[]{7, 1, 3, 1, 7};
            case '4' -> new int[]{5, 5, 7, 1, 1};
            case '5' -> new int[]{7, 4, 7, 1, 7};
            case '6' -> new int[]{7, 4, 7, 5, 7};
            case '7' -> new int[]{7, 1, 2, 2, 2};
            case '8' -> new int[]{7, 5, 7, 5, 7};
            case '9' -> new int[]{7, 5, 7, 1, 7};
            case ' ' -> new int[]{0, 0, 0, 0, 0};
            case '-' -> new int[]{0, 0, 7, 0, 0};
            case '.' -> new int[]{0, 0, 0, 0, 2};
            case '#' -> new int[]{2, 7, 2, 7, 2};
            case '!' -> new int[]{2, 2, 2, 0, 2};
            case '/' -> new int[]{1, 1, 2, 4, 4};
            case ':' -> new int[]{0, 2, 0, 2, 0};
            case '+' -> new int[]{0, 2, 7, 2, 0};
            default -> new int[]{7, 5, 5, 5, 7};
        };
    }
}
