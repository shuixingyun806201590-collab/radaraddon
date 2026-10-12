package com.yourname.radaraddon.navalfc;

import net.minecraft.world.phys.Vec3;

/** 反炮兵电池。必须独立顶层类，禁止 {@code CounterBatteryOps$Battery}。 */
public record CounterBatteryBattery(long shipId, Vec3 pos, int rpm, int conf, int inflight, int lastTick) {}
