package com.yourname.radaraddon.client.observer.replay;

import java.util.List;
import com.yourname.radaraddon.observer.ReplayCombatEvent;

/** A bounded local visual recording, not a simulation or a full world backup. */
public record ReplayClip(int version, String dimension, long startedAtEpochMs, String stopReason,
                         List<ReplayBody> bodies, List<ReplayFrame> frames, String mapKey,List<ReplayCombatEvent> events) {
    public static final String SCOPE_NOTE = "客户端已同步载具姿态、初始方块外观及 Projectile 实体轨迹；不含服务端逻辑弹药、地形、烟雾、爆炸、破坏过程和方块实体动画";
    public ReplayClip { bodies = List.copyOf(bodies); frames = List.copyOf(frames); mapKey = mapKey == null ? "" : mapKey; events=List.copyOf(events); }
    public ReplayClip(int version,String dimension,long started,String reason,List<ReplayBody> bodies,List<ReplayFrame> frames,String mapKey){
        this(version,dimension,started,reason,bodies,frames,mapKey,List.of());
    }
    public ReplayClip(int version, String dimension, long startedAtEpochMs, String stopReason,
                      List<ReplayBody> bodies, List<ReplayFrame> frames) {
        this(version, dimension, startedAtEpochMs, stopReason, bodies, frames, "");
    }

    public static final String COMBAT_SCOPE=SCOPE_NOTE+"。另存服务器确认的雷达锁定、导弹命中和载具摧毁。";
    public String scopeNote() { return version>=5?COMBAT_SCOPE:SCOPE_NOTE; }

    public long durationMillis() { return Math.max(frames.isEmpty()?0:frames.get(frames.size()-1).timeMillis(),events.isEmpty()?0:events.get(events.size()-1).timeMillis()); }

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
