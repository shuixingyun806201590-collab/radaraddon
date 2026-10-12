package com.yourname.radaraddon.navalfc;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** 反炮兵射速累计。必须独立顶层类，禁止 {@code CounterBatteryOps$BatteryAcc}。 */
public final class CounterBatteryAcc {
    public long shipId;
    public Vec3 pos = Vec3.ZERO;
    public final List<Integer> fires = new ArrayList<>();
    public int inflight;
    public int lastTick;
}
