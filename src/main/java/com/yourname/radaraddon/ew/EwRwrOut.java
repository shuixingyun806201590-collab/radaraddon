package com.yourname.radaraddon.ew;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** ESM / 机载 RWR 采样结果。必须顶层类，禁止塞进 ESM tick 内部 record。 */
public final class EwRwrOut {
    public static final byte NONE = 0;
    public static final byte SEARCH = 1;
    public static final byte FCR = 2;
    public static final byte MSL = 3;

    public int threatDir = -1;
    public int threatLevel;
    public boolean locked;
    public byte rwrKind;
    public int packed;
    public BlockPos radarPos;
    public long radarShipId;
    public Vec3 radarWorld;
    /** 采样器已经抖动过的方位。只给 AI 入口留底，玩家显示不读它。 */
    public double bearingDeg = Double.NaN;

    public void clear() {
        threatDir = -1;
        threatLevel = 0;
        locked = false;
        rwrKind = 0;
        packed = 0;
        radarPos = null;
        radarShipId = 0L;
        radarWorld = null;
        bearingDeg = Double.NaN;
    }
}
