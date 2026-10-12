package com.yourname.radaraddon.cannon.naval;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 巨炮方块碰撞/外观盒，与 block JSON 的 from/to 对齐。顶层类。
 */
public final class NavalCannonShapes {

	/** 身管 {@code naval_cannon_barrel.json} */
	public static final VoxelShape BARREL = Block.box(-7.0, 0.0, -7.0, 23.0, 16.0, 23.0);
	/** 叠层身管 */
	public static final VoxelShape BUILT_UP_BARREL = Block.box(-8.0, 0.0, -8.0, 24.0, 16.0, 24.0);
	/** 叠层药室 */
	public static final VoxelShape CHAMBER = Block.box(-12.0, 0.0, -12.0, 28.0, 16.0, 28.0);
	/** 螺闩壳体（朝向面薄板） */
	public static final VoxelShape BREECH = Block.box(-10.0, 0.0, -10.0, 26.0, 8.0, 26.0);
	/** 螺栓：对齐 CBC 锁柱，按加粗锁放大，活塞/强力胶才能打到 */
	public static final VoxelShape BREECH_LOCK = Block.box(-4.0, 8.0, -4.0, 20.0, 20.0, 20.0);
	/** 药包 */
	public static final VoxelShape POWDER = Block.box(-4.0, 0.0, -4.0, 20.0, 16.0, 20.0);
	/** HE/AP/实心弹，沿朝向 2 格长 */
	public static final VoxelShape SHELL = Block.box(-4.0, 0.0, -4.0, 20.0, 32.0, 20.0);

	private NavalCannonShapes() {}
}
