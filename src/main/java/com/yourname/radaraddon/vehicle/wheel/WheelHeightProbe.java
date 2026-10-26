package com.yourname.radaraddon.vehicle.wheel;

/**
 * 地形高度探针：从 {@code yTop} 往下找 (x, z) 这一列第一块有碰撞的方块顶面，最多找到 {@code yBottom}。
 * 找不到（含未加载区块）返回 NaN。顶层接口。
 * <p>
 * 游戏里由 {@link WheelLevelProbe} 实现（主线程、只读已加载区块）；离线仿真用解析地形实现。
 */
public interface WheelHeightProbe {
	double top(double x, double z, double yTop, double yBottom);
}
