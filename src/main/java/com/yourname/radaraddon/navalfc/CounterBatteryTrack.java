package com.yourname.radaraddon.navalfc;

import net.minecraft.world.phys.Vec3;

/** 反炮兵弹道。必须独立顶层类，禁止 {@code CounterBatteryOps$Track}。 */
public record CounterBatteryTrack(int id, Vec3 pos, Vec3 origin, long shipId, int age) {}
