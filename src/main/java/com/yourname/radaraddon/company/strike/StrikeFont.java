package com.yourname.radaraddon.company.strike;

import java.util.HashMap;
import java.util.Map;

/**
 * 侦察照片上的笔画字：每个字是若干折线，网格 x 0..4、y 0..6（y 向下）。
 * 印字（胶片编号、比例尺）规整画；粉笔批注由渲染器给顶点加抖动。
 */
public final class StrikeFont {

    private StrikeFont() {}

    public static final int W = 4, H = 6, ADVANCE = 6;

    private static final Map<Character, int[][]> GLYPHS = new HashMap<>();

    private static void g(char c, int[]... strokes) {
        GLYPHS.put(c, strokes);
    }

    static {
        g('0', new int[]{0, 0, 4, 0, 4, 6, 0, 6, 0, 0}, new int[]{4, 0, 0, 6});
        g('1', new int[]{1, 1, 2, 0, 2, 6}, new int[]{1, 6, 3, 6});
        g('2', new int[]{0, 1, 1, 0, 3, 0, 4, 1, 4, 2, 0, 6, 4, 6});
        g('3', new int[]{0, 0, 4, 0, 2, 2, 4, 3, 4, 5, 3, 6, 0, 6});
        g('4', new int[]{3, 6, 3, 0, 0, 4, 4, 4});
        g('5', new int[]{4, 0, 0, 0, 0, 3, 3, 3, 4, 4, 4, 5, 3, 6, 0, 6});
        g('6', new int[]{4, 0, 1, 0, 0, 1, 0, 6, 4, 6, 4, 3, 0, 3});
        g('7', new int[]{0, 0, 4, 0, 1, 6});
        g('8', new int[]{0, 0, 4, 0, 4, 6, 0, 6, 0, 0}, new int[]{0, 3, 4, 3});
        g('9', new int[]{4, 3, 0, 3, 0, 0, 4, 0, 4, 6, 0, 6});
        g('A', new int[]{0, 6, 2, 0, 4, 6}, new int[]{1, 3, 3, 3});
        g('B', new int[]{0, 0, 0, 6, 3, 6, 4, 5, 4, 4, 3, 3, 0, 3}, new int[]{0, 0, 3, 0, 4, 1, 4, 2, 3, 3});
        g('C', new int[]{4, 0, 0, 0, 0, 6, 4, 6});
        g('D', new int[]{0, 0, 0, 6, 3, 6, 4, 4, 4, 2, 3, 0, 0, 0});
        g('E', new int[]{4, 0, 0, 0, 0, 6, 4, 6}, new int[]{0, 3, 3, 3});
        g('F', new int[]{4, 0, 0, 0, 0, 6}, new int[]{0, 3, 3, 3});
        g('G', new int[]{4, 1, 4, 0, 0, 0, 0, 6, 4, 6, 4, 3, 2, 3});
        g('H', new int[]{0, 0, 0, 6}, new int[]{4, 0, 4, 6}, new int[]{0, 3, 4, 3});
        g('I', new int[]{1, 0, 3, 0}, new int[]{2, 0, 2, 6}, new int[]{1, 6, 3, 6});
        g('J', new int[]{4, 0, 4, 5, 3, 6, 1, 6, 0, 5});
        g('K', new int[]{0, 0, 0, 6}, new int[]{4, 0, 0, 3, 4, 6});
        g('L', new int[]{0, 0, 0, 6, 4, 6});
        g('M', new int[]{0, 6, 0, 0, 2, 3, 4, 0, 4, 6});
        g('N', new int[]{0, 6, 0, 0, 4, 6, 4, 0});
        g('O', new int[]{1, 0, 3, 0, 4, 1, 4, 5, 3, 6, 1, 6, 0, 5, 0, 1, 1, 0});
        g('P', new int[]{0, 6, 0, 0, 4, 0, 4, 3, 0, 3});
        g('Q', new int[]{1, 0, 3, 0, 4, 1, 4, 5, 3, 6, 1, 6, 0, 5, 0, 1, 1, 0}, new int[]{2, 4, 4, 6});
        g('R', new int[]{0, 6, 0, 0, 4, 0, 4, 3, 0, 3, 4, 6});
        g('S', new int[]{4, 0, 0, 0, 0, 3, 4, 3, 4, 6, 0, 6});
        g('T', new int[]{0, 0, 4, 0}, new int[]{2, 0, 2, 6});
        g('U', new int[]{0, 0, 0, 6, 4, 6, 4, 0});
        g('V', new int[]{0, 0, 2, 6, 4, 0});
        g('W', new int[]{0, 0, 1, 6, 2, 3, 3, 6, 4, 0});
        g('X', new int[]{0, 0, 4, 6}, new int[]{4, 0, 0, 6});
        g('Y', new int[]{0, 0, 2, 3, 4, 0}, new int[]{2, 3, 2, 6});
        g('Z', new int[]{0, 0, 4, 0, 0, 6, 4, 6});
        g('-', new int[]{1, 3, 3, 3});
        g('/', new int[]{4, 0, 0, 6});
        g('.', new int[]{2, 6, 2, 6});
        g(':', new int[]{2, 2, 2, 2}, new int[]{2, 5, 2, 5});
        g('#', new int[]{1, 0, 1, 6}, new int[]{3, 0, 3, 6}, new int[]{0, 2, 4, 2}, new int[]{0, 4, 4, 4});
        g('+', new int[]{2, 1, 2, 5}, new int[]{0, 3, 4, 3});
    }

    /** 该字的折线（每条 x0,y0,x1,y1,...）；未知字返回空。空格也是空。 */
    public static int[][] strokes(char c) {
        int[][] s = GLYPHS.get(Character.toUpperCase(c));
        return s == null ? new int[0][] : s;
    }

    public static boolean known(char c) {
        return c == ' ' || GLYPHS.containsKey(Character.toUpperCase(c));
    }
}
