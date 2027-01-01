package com.yourname.radaraddon.client.radio;

import java.util.Random;

/** 两类电台共享一个固定长度的播单。换世界时丢弃整轮。 */
final class RadioAmbientProgram {
    static final int CLIPS = 20;
    static final int RANGE = 16;
    static final int HALL_RANGE = 10;
    private final Random random;
    private final int[] bag = new int[CLIPS];
    private int left;
    private int last = -1;

    RadioAmbientProgram(Random random) {
        this.random = random;
        for (int i = 0; i < CLIPS; i++) bag[i] = i;
    }

    int take() {
        if (left == 0) {
            left = CLIPS;
            for (int i = CLIPS - 1; i > 0; i--) swap(i, random.nextInt(i + 1));
            if (bag[CLIPS - 1] == last) swap(CLIPS - 1, random.nextInt(CLIPS - 1));
        }
        return last = bag[--left];
    }

    private void swap(int i, int j) {
        int old = bag[i];
        bag[i] = bag[j];
        bag[j] = old;
    }

    int pauseTicks() {
        return 80 + random.nextInt(161);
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
