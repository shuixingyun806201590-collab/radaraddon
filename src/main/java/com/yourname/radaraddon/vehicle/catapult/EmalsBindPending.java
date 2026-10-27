package com.yourname.radaraddon.vehicle.catapult;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** 一次待完成的控制台绑定：控制台所在维度、位置、过期游戏刻。顶层 record。 */
public record EmalsBindPending(ResourceKey<Level> dim, BlockPos controller, long expires) {
}
