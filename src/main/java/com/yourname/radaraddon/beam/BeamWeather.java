package com.yourname.radaraddon.beam;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** MC 适配：取该格天气，交给 {@link BeamWeatherMath}。顶层类，供光矛与以后的光束近防共用。 */
public final class BeamWeather {
    private BeamWeather() {}

    public static double factor(Level level, BlockPos pos) {
        if (level == null || pos == null) return BeamWeatherMath.CLEAR;
        // isRainingAt 已含：正在下雨 + 露天 + 该生物群系降水为雨；isThundering 为全局。
        // 用 precipitation 高度图上方一格，炮在屋檐下也按露天顶算（防止“盖个顶就免雨”只对炮口生效的怪状）。
        BlockPos sky = new BlockPos(pos.getX(), Math.max(pos.getY(), level.getHeight(
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ())), pos.getZ());
        boolean rain = level.isRainingAt(sky);
        return BeamWeatherMath.factor(rain, level.isThundering());
    }
}
