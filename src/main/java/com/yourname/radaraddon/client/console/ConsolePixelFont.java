package com.yourname.radaraddon.client.console;

/**
 * 3×5 像素字体（PL-008 A3 r5）：铭牌、告警字牌、数码管的真字。每个像素在网格里是一块扁方片（{@link ConsolePartMesh}），
 * 字比面板贴图细一档（同原版告示牌：字比木纹细）。只含大写字母、数字与少量符号；其余字符画成空格。纯 Java。
 */
public final class ConsolePixelFont {

    public static final int W = 3, H = 5;
    private static final String CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-./:+";
    /** 每字 5 行，每行 3 位（高位在左） */
    private static final int[][] ROWS = {
            {7, 5, 5, 5, 7}, {2, 6, 2, 2, 7}, {7, 1, 7, 4, 7}, {7, 1, 7, 1, 7}, {5, 5, 7, 1, 1},
            {7, 4, 7, 1, 7}, {7, 4, 7, 5, 7}, {7, 1, 2, 2, 2}, {7, 5, 7, 5, 7}, {7, 5, 7, 1, 7},
            {2, 5, 7, 5, 5}, {6, 5, 6, 5, 6}, {7, 4, 4, 4, 7}, {6, 5, 5, 5, 6}, {7, 4, 6, 4, 7},
            {7, 4, 6, 4, 4}, {7, 4, 5, 5, 7}, {5, 5, 7, 5, 5}, {7, 2, 2, 2, 7}, {1, 1, 1, 5, 7},
            {5, 5, 6, 5, 5}, {4, 4, 4, 4, 7}, {5, 7, 5, 5, 5}, {5, 7, 7, 7, 5}, {7, 5, 5, 5, 7},
            {7, 5, 7, 4, 4}, {7, 5, 5, 7, 1}, {6, 5, 6, 5, 5}, {7, 4, 7, 1, 7}, {7, 2, 2, 2, 2},
            {5, 5, 5, 5, 7}, {5, 5, 5, 5, 2}, {5, 5, 7, 7, 5}, {5, 5, 2, 5, 5}, {5, 5, 2, 2, 2},
            {7, 1, 2, 4, 7}, {0, 0, 7, 0, 0}, {0, 0, 0, 0, 2}, {1, 1, 2, 4, 4}, {0, 2, 0, 2, 0},
            {0, 2, 7, 2, 0}};

    private ConsolePixelFont() {}

    /** 字形第 row 行（0 = 顶）第 col 列是否着色。 */
    public static boolean pixel(char c, int col, int row) {
        int i = CHARS.indexOf(Character.toUpperCase(c));
        if (i < 0 || col < 0 || col >= W || row < 0 || row >= H) return false;
        return (ROWS[i][row] >> (W - 1 - col) & 1) != 0;
    }

    /** 按宽度把文字切成至多 {@code lines} 行（优先在空格处断行）。 */
    public static String[] wrap(String text, int perLine, int lines) {
        String t = text == null ? "" : text.trim().toUpperCase();
        String[] out = new String[lines];
        for (int l = 0; l < lines; l++) {
            if (t.length() <= perLine) {
                out[l] = t;
                t = "";
                continue;
            }
            int cut = t.lastIndexOf(' ', perLine);
            if (cut <= 0) cut = perLine;
            out[l] = t.substring(0, cut).trim();
            t = t.substring(cut).trim();
        }
        return out;
    }
}
