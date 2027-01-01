package com.yourname.radaraddon.client.radio;

import java.util.Random;

/** 同一来源的通联按呼叫、应答顺序连播，转场音只在组尾出现。编号与资源后缀对应。 */
final class RadioAmbientProgram {
    private static final int[][] GROUPS = {
        {21, 22, 14, 23, 24, 25, 26, 17, 15, 27, 28, 29, 30, 16, 18, 4, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41, 42, 43},
        {1, 44, 45, 46, 47, 2, 48, 49, 50, 51, 52, 53, 54, 55, 3, 56, 19},
        {57, 58, 59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 73, 74},
        {5, 75, 6, 7, 76, 8, 77, 78, 79, 80, 81, 82, 20},
        {9, 83, 10, 84, 96, 86, 87, 88, 11, 89, 90, 91, 92, 93, 94, 95, 12, 85, 13, 97, 98}
    };
    static final int CLIPS = 98;
    static final int RANGE = 16;
    static final int HALL_RANGE = 10;
    private final Random random;
    private int group, line;

    RadioAmbientProgram(Random random) {
        this.random = random;
    }

    int current() {
        return GROUPS[group][line] - 1;
    }

    void advance() {
        if (++line == GROUPS[group].length) {
            group = (group + 1) % GROUPS.length;
            line = 0;
        }
    }

    boolean atBoundary() {
        return line == 0;
    }

    int pauseTicks() {
        return atBoundary() ? 80 + random.nextInt(41) : 26 + random.nextInt(27);
    }

    static int radius(boolean hall) {
        return hall ? HALL_RANGE : RANGE;
    }

    static float gain(boolean hall, boolean browsing, boolean key, double distance) {
        if (!(distance < radius(hall))) return 0;
        float base = hall ? (browsing ? .13f : .35f) : .80f;
        // 两条播放器都按 16 格做线性衰减。呼叫电台只补偿短半径的差值。
        if (hall) base *= (float) ((1 - distance / HALL_RANGE) / (1 - distance / RANGE));
        return key ? .19f * base : base;
    }
}
