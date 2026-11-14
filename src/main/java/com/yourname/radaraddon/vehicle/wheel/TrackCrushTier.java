package com.yourname.radaraddon.vehicle.wheel;

/**
 * GT-1 R2 碾压档次（顶层 record，纯 Java）：普通履带 {@link #NORMAL} = {@link TrackCrush} 原常量（逐位不变）；巨型履带 {@link #GIANT}
 * （用户 11-14「也压不了什么建筑物」）：墙最厚 {@link #thickMax} 层、一列最高 {@link #columnMax} 格、比能按车重算时车重上限 {@link #massMax}
 * kg（巨型几百吨，原来夹到 60 t）。硬度上限（铁块以上不碎）、天然地形只能 1 层、速度门槛与普通履带相同。
 *
 * @param thickMax  墙最厚几层还碾得动
 * @param columnMax 一列至多几格
 * @param massMax   比能里车重的上限 kg
 */
public record TrackCrushTier(int thickMax, int columnMax, double massMax) {
	public static final TrackCrushTier NORMAL = new TrackCrushTier(TrackCrush.THICK_MAX, TrackCrush.COLUMN_MAX, TrackCrush.MASS_MAX);
	public static final TrackCrushTier GIANT = new TrackCrushTier(6, 8, 600_000.0);
}
