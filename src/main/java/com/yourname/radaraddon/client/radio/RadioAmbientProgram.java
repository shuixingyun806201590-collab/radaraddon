package com.yourname.radaraddon.client.radio;

import java.util.Random;

/** 每行对应一组原带，行内每个数字是一次完整通联的分段数。资源按播放顺序连续编号。 */
final class RadioAmbientProgram {
    private static final int[][] EXCHANGES = {
        {3, 3, 2},
        {1, 1, 1, 1},
        {1, 1, 1, 2},
        {1, 2, 3}
    };
    static final int CLIPS = 23;
    static final int RANGE = 16;
    static final int HALL_RANGE = 10;
    private final Random random;
    private int group, exchange, part, clip;

    RadioAmbientProgram(Random random) {
        this.random = random;
    }

    int current() {
        return clip;
    }

    void advance() {
        clip = (clip + 1) % CLIPS;
        if (++part < EXCHANGES[group][exchange]) return;
        part = 0;
        if (++exchange < EXCHANGES[group].length) return;
        exchange = 0;
        group = (group + 1) % EXCHANGES.length;
    }

    boolean startsExchange() {
        return part == 0;
    }

    boolean atBoundary() {
        return startsExchange() && exchange == 0;
    }

    int pauseTicks() {
        if (!startsExchange()) return 4 + random.nextInt(4);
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
