package com.yourname.radaraddon.ai.ground.body;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * GV-12：参考蓝图里的结构炮塔（{@link GroundTurretGraft} 从随包 {@code default-T72.nbt} 读出）：相对炮座的方块、方块状态、方块实体数据、
 * 相关的强力胶盒，以及参考炮座 / companion 的朝向（目标船朝向不同就不移植）。顶层数据类。
 */
public final class GroundTurretGraftRef {
	public final List<BlockPos> rel = new ArrayList<>();
	public final List<BlockState> states = new ArrayList<>();
	/** Block entity data (null = none), coordinates to be rewritten on placement. */
	public final List<CompoundTag> be = new ArrayList<>();
	/** Glue boxes touching the turret, relative to the mount. */
	public final List<AABB> glue = new ArrayList<>();
	public String mountFacing = "", companionFacing = "";
	/** Companion position relative to the mount (it must be on the target hull already). */
	public BlockPos companionRel = BlockPos.ZERO;
	public int gunBlocks, shellBlocks;
}
