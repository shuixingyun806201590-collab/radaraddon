package com.yourname.radaraddon.client.lesson;

/** 思索粒子。必须顶层类。 */
public final class LessonSpark {
    public float x, y, z;
    public float vx, vy, vz;
    public float r, g, b, a;
    public float size;
    public int life;
    public int maxLife;
    public byte kind;

    public static final byte BURST = 0;
    public static final byte SCAN = 1;
    public static final byte PING = 2;
    public static final byte RING = 3;
    public static final byte BEAM = 4;

    public LessonSpark(float x, float y, float z, float vx, float vy, float vz,
                       float r, float g, float b, float a, float size, int life, byte kind) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.r = r;
        this.g = g;
        this.b = b;
        this.a = a;
        this.size = size;
        this.life = life;
        this.maxLife = Math.max(1, life);
        this.kind = kind;
    }
}
