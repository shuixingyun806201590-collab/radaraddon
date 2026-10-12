package com.yourname.radaraddon;

import net.minecraft.core.BlockPos;

/** 自卫 jam 条目。顶层类，禁止塞回 JammingRegistry 内部。 */
public final class JammingEntry {
    public final BlockPos jammerPos;
    public final long startTick;
    public final int duration;
    public final double range;

    public JammingEntry(BlockPos jammerPos, long startTick, int duration, double range) {
        this.jammerPos = jammerPos;
        this.startTick = startTick;
        this.duration = duration;
        this.range = range;
    }

    public BlockPos jammerPos() {
        return jammerPos;
    }

    public long startTick() {
        return startTick;
    }

    public int duration() {
        return duration;
    }

    public double range() {
        return range;
    }
}
