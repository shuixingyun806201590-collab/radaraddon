package com.yourname.radaraddon.client.display;

import java.util.ArrayDeque;

/**
 * 火控态势「在途弹」轨迹。必须独立顶层类：挂在 {@link SensorFeedCache} 上的内部类
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}
 *（思索 GUI / 火控屏每帧都会走到）。
 */
public final class FcrStrikeTrack {
    public int munitionId;
    public long targetId;
    public String label = "";
    public byte result = -1;
    public float relX, relY, relZ;
    public float velX, velZ;
    public boolean hasRel;
    public float progress;
    public float remainSec;
    public long updatedAtMs;
    public long settleUntilMs;
    public final ArrayDeque<float[]> trail = new ArrayDeque<>();
}
