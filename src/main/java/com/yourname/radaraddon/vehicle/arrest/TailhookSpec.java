package com.yourname.radaraddon.vehicle.arrest;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * 一只尾钩（主线程每 tick 由尾钩方块实体放进飞机的车轮 inducer，物理线程只读）。顶层 record，不可变。
 *
 * @param key      尾钩方块在飞机船坞里的 {@code BlockPos.asLong}
 * @param pivot    钩臂铰点（飞机船坞坐标）
 * @param aft      朝后（飞机船坞系，单位）
 * @param down     朝下（飞机船坞系，单位）
 * @param armLen   臂长 m
 * @param lowered  放下指令（红石或 HUD 手柄）
 * @param worldKey 飞机所在维度的世界键（只和同维度的陆上阻拦索配对）
 */
public record TailhookSpec(long key, WheelVec pivot, WheelVec aft, WheelVec down, double armLen, boolean lowered, long worldKey) {
}
