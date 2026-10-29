package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 G 一次碾压判定的结果（{@link TrackCrush#decide}）。顶层 record，纯 Java。
 *
 * @param crush  拆不拆（整列一起拆；不拆就照旧顶住 / 爬）
 * @param count  从接触那格往上连续合格的格数（0 = 接触那格本身不合格）
 * @param cost   拆这一列耗掉的能量 J（{@link TrackCrush#decide}：单层只耗一点，两 / 三层按厚度、硬度与车重）
 * @param energy 车朝墙的动能 J（½ m u²）
 * @param after  拆完剩下的朝墙速度 m/s（√(u² − 2C/m)）；不拆 = 原速度
 */
public record TrackCrushVerdict(boolean crush, int count, double cost, double energy, double after) {
}
