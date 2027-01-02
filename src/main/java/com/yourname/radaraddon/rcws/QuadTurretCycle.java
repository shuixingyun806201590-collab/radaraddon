package com.yourname.radaraddon.rcws;

import java.util.function.IntPredicate;
import net.minecraft.nbt.CompoundTag;

/** Barrel order matches the front view, left to right then top to bottom. */
public final class QuadTurretCycle {
    public static final float ELEVATION = 55;
    public static final double PIVOT_Y = 9.62 / 16, PIVOT_Z = -.36 / 16;
    static final int INTERVAL = 5;
    private int next, delay;
    int next(){return next;}
    private final int[] recoil = new int[4];

    public boolean tick(int power, DualTurretFeed feed, IntPredicate launch) {
        if (delay > 0) delay--;
        if (power <= 0 || delay != 0 || !feed.ready(0) || !launch.test(next)) return false;
        next = (next + 1) & 3;
        delay = INTERVAL;
        feed.consume(0);
        return true;
    }

    void save(CompoundTag tag) {
        tag.putInt("nextBarrel", next);
        tag.putInt("glDelay", delay);
    }

    void load(CompoundTag tag) {
        next = tag.getInt("nextBarrel") & 3;
        delay = Math.max(0, Math.min(INTERVAL, tag.getInt("glDelay")));
    }

    void kick(int barrel) { recoil[barrel] = INTERVAL; }
    void advance() {
        for (int i = 0; i < recoil.length; i++) if (recoil[i] > 0) recoil[i]--;
    }

    float recoil(int barrel, float partial) {
        return Math.max(0, recoil[barrel] - partial) * .18f;
    }
}
