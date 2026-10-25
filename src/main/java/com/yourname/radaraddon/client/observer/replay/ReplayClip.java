package com.yourname.radaraddon.client.observer.replay;

import java.util.List;

/** A bounded local visual recording, not a simulation or a full world backup. */
public record ReplayClip(int version, String dimension, long startedAtEpochMs, String stopReason,
                         List<ReplayBody> bodies, List<ReplayFrame> frames, String mapKey) {
    public static final String SCOPE_NOTE = "客户端已同步载具姿态、初始方块外观及 Projectile 实体轨迹；不含服务端逻辑弹药、地形、烟雾、爆炸、破坏过程和方块实体动画";
    public ReplayClip { bodies = List.copyOf(bodies); frames = List.copyOf(frames); mapKey = mapKey == null ? "" : mapKey; }
    public ReplayClip(int version, String dimension, long startedAtEpochMs, String stopReason,
                      List<ReplayBody> bodies, List<ReplayFrame> frames) {
        this(version, dimension, startedAtEpochMs, stopReason, bodies, frames, "");
    }

    public String scopeNote() { return SCOPE_NOTE; }

    public long durationMillis() { return frames.isEmpty() ? 0 : frames.get(frames.size() - 1).timeMillis(); }

    /** Index at or immediately before time; clamped at either endpoint. Empty clips return -1. */
    public int floorFrame(long timeMillis) {
        if (frames.isEmpty()) return -1;
        int lo = 0, hi = frames.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (frames.get(mid).timeMillis() <= timeMillis) lo = mid; else hi = mid - 1;
        }
        return lo;
    }
}
