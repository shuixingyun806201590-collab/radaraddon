package com.yourname.radaraddon.beam;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** MC 适配：取该格天气，交给 {@link BeamWeatherMath}。顶层类，供光矛与以后的光束近防共用。 */
public final class BeamWeather {
    private BeamWeather() {}

    public static double factor(Level level, BlockPos pos) {
        return factor(level, pos, BeamWeatherMath.RAIN, BeamWeatherMath.THUNDER);
    }

    /** LZ-1：同一天气判定，系数由武器给（小型光束近防塔 0.5 / 0.25）。 */
    public static double factor(Level level, BlockPos pos, double rain, double thunder) {
        if (level == null || pos == null) return BeamWeatherMath.CLEAR;
        // isRainingAt 已含：正在下雨 + 露天 + 该生物群系降水为雨；区域模式下雷暴也取炮位。
        // 用 precipitation 高度图上方一格，炮在屋檐下也按露天顶算（防止“盖个顶就免雨”只对炮口生效的怪状）。
        BlockPos sky = new BlockPos(pos.getX(), Math.max(pos.getY(), level.getHeight(
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ())), pos.getZ());
        boolean raining = level.isRainingAt(sky);
        boolean storm=com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(level)
                ? raining && com.yourname.radaraddon.weather.RegionalWeatherAccess.stormingAt(level,sky)
                : level.isThundering();
        return BeamWeatherMath.factor(raining,storm,rain,thunder);
    }
}
