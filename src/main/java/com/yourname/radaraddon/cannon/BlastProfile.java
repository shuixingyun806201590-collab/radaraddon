package com.yourname.radaraddon.cannon;

/** Client feedback only. Lengths are world blocks, times are game ticks.
 * The flash and near-surface pressure front share a maximum radius. */
public enum BlastProfile {
    //           bank  reach  radius  life   smoke diameter/life   sparks  speed   gain   shake/ticks/range
    LIGHT       (127,   80,   .43,  2.5,    .72,  6,               8, .23,    .22f,    0, 0,   0),
    COMPACT     ( 20,  200,  1.08,  2.8,   1.62, 16,              12, .41,    .37f,  .22, 1,  15),
    MEDIUM      ( 30,  320,  1.68,  3.1,   2.60, 34,              15, .56,    .51f,  .47, 2,  24),
    HEAVY       ( 40,  380,  1.86,  3.3,   3.16, 44,              17, .70,    .61f,  .98, 3,  34),
    LONG        ( 57,  460,  2.06,  3.6,   3.88, 56,              20, .86,    .69f, 1.55, 4,  44),
    LARGE       ( 75,  560,  2.26,  3.9,   4.62, 68,              23, 1.05,   .77f, 2.15, 5,  56),
    MAIN_105    (105,  720,  3.50,  4.4,   5.90, 78,              30, 1.26,   .84f, 2.86, 6,  72),
    MAIN_120    (120,  810,  3.96,  4.9,   7.50, 90,              36, 1.52,   .92f, 3.52, 8,  88),
    MAIN_125    (125,  900,  4.40,  5.4,   8.90, 98,              40, 1.74,   .99f, 4.10, 9, 100);

    public final double radius, flashTicks, smokeDiameter, speed, shake;
    public final int smokeTicks, sparks, shakeTicks, range, reach;
    public final String event;
    public final float gain;

    BlastProfile(int bank, int reach, double radius, double flashTicks, double smokeDiameter, int smokeTicks,
                 int sparks, double speed, float gain, double shake, int shakeTicks, int range) {
        this.event = "cannon_mix.blast." + bank;
        this.reach = reach;
        this.radius = radius;
        this.flashTicks = flashTicks;
        this.smokeDiameter = smokeDiameter;
        this.smokeTicks = smokeTicks;
        this.sparks = sparks;
        this.speed = speed;
        this.gain = gain;
        this.shake = shake;
        this.shakeTicks = shakeTicks;
        this.range = range;
    }

    public static BlastProfile of(int mm) {
        return switch (mm) {
            case 12 -> LIGHT;
            case 20, 21, 22, 23, 24, 25 -> COMPACT;
            case 30 -> MEDIUM;
            case 40 -> HEAVY;
            case 57 -> LONG;
            case 75 -> LARGE;
            case 105 -> MAIN_105;
            case 120 -> MAIN_120;
            case 125 -> MAIN_125;
            default -> throw new IllegalArgumentException("Unsupported impact bore " + mm);
        };
    }

    public double pulse(double distance) {
        if (!(distance >= 0 && distance < range)) return 0;
        double t = Math.max(0, (distance / range - .2) / .8);
        return shake * (1 - t*t*(3-2*t));
    }

    /** The surface-hit recordings have different transient mastering. Keep that trim off payloads. */
    public float volume(double distance) {
        if (!(distance >= 0 && distance < reach)) return 0;
        return (float)(gain * Math.min(1, 4*(1-distance/reach)) / (1+distance/320));
    }
}
