package com.yourname.radaraddon.vehicle.arrest;

import net.minecraft.core.Direction;

/** {@link LandingLensIndex} 的一条：透镜朝向（= 舰尾方向）与登记时的游戏刻。顶层 record。 */
public record LandingLensEntry(Direction facing, long gameTime) {
}
