package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 G 碾压判定要的一格方块事实：主线程 {@link TrackCrushService} 从世界里读（只读已加载区块），纯 Java 判定 {@link TrackCrush}
 * 只看这些，离线测试直接造。顶层 record，纯 Java。
 *
 * @param loaded      这一格的区块已加载（没加载的一律不碰，也不为它去加载）
 * @param onShip      这一格在某艘 VS 船上（船坞坐标）：只碾世界里的地形 / 建筑，不拆别的船
 * @param air         空气
 * @param fluid       有流体（水 / 岩浆 / 含水方块）
 * @param blockEntity 有方块实体（箱子、机器、履带……）
 * @param solid       有碰撞箱（没碰撞的花草、火把不算墙）
 * @param hardness    destroySpeed（原版硬度；−1 = 不可破坏）
 * @param backed      后面顶着：沿碾压方向 d 的 pos + d 或 pos + 2d（同高）有碰撞箱，或那一格的区块没加载（土堆、山坡、厚墙）
 * @param guarded     项目破坏保护不许拆（CBC 禁止方块破坏、打击区、米卢打击区，同 {@code WeaponDestructionService.mayAlterSurface}）
 */
public record TrackCrushBlock(boolean loaded, boolean onShip, boolean air, boolean fluid, boolean blockEntity, boolean solid,
		double hardness, boolean backed, boolean guarded) {

	/** 一格加载着的世界方块：不在船上、非空气、无流体、无方块实体、有碰撞、不受保护；硬度与后面顶没顶着另给。 */
	public static TrackCrushBlock of(double hardness, boolean backed) {
		return new TrackCrushBlock(true, false, false, false, false, true, hardness, backed, false);
	}
}
