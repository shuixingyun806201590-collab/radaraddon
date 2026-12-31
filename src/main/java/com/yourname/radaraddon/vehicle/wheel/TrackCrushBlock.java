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
 * @param thick       墙在这一高度有几层厚：从这一格沿碾压方向 d 连续有碰撞箱的格数（本格算 1），量到 {@link TrackCrush#THICK_MAX} + 1
 *                    为止；后面哪格的区块没加载也按 {@link TrackCrush#THICK_MAX} + 1 算（TR-6 G R1 取代原"后面顶着"布尔）
 * @param terrain     天然地形方块（泥土 / 沙 / 砂砾 / 天然石头 / 黏土 / 雪块……）：只有单层时能碾（土堆、山坡碾不动）
 * @param guarded     项目破坏保护不许拆（CBC 禁止方块破坏、打击区、米卢打击区，同 {@code WeaponDestructionService.mayAlterSurface}）
 * @param tree        GT-1 R4 树的一部分：树干（原版 {@code #minecraft:logs}：原木 / 木头 / 去皮 / 菌柄 / 菌核）+ 天然蜂巢（{@code bee_nest}，挂在树枝下，
 *                    树干推倒后悬在半空、带方块实体碾不动——离线把巨型履带卡死在它上面）：巨型履带车身碰到就推倒（{@link TrackFoliage}）
 */
public record TrackCrushBlock(boolean loaded, boolean onShip, boolean air, boolean fluid, boolean blockEntity, boolean solid,
		double hardness, int thick, boolean terrain, boolean guarded, boolean tree, boolean fragile) {

    public TrackCrushBlock(boolean loaded, boolean onShip, boolean air, boolean fluid, boolean blockEntity, boolean solid,
            double hardness, int thick, boolean terrain, boolean guarded, boolean tree) {
        this(loaded,onShip,air,fluid,blockEntity,solid,hardness,thick,terrain,guarded,tree,false);
    }

	/** R4 前的十项（不是树干）：原有调用 / 离线测试照旧。 */
	public TrackCrushBlock(boolean loaded, boolean onShip, boolean air, boolean fluid, boolean blockEntity, boolean solid,
			double hardness, int thick, boolean terrain, boolean guarded) {
		this(loaded, onShip, air, fluid, blockEntity, solid, hardness, thick, terrain, guarded, false);
	}

	/** 一格加载着的世界建筑方块：不在船上、非空气、无流体、无方块实体、有碰撞、不受保护、不是天然地形；硬度与厚度另给。 */
	public static TrackCrushBlock of(double hardness, int thick) {
		return of(hardness, thick, false);
	}

	/** 同上，{@code terrain} = 天然地形方块。 */
	public static TrackCrushBlock of(double hardness, int thick, boolean terrain) {
		return new TrackCrushBlock(true, false, false, false, false, true, hardness, thick, terrain, false);
	}
}
