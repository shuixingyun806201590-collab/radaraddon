package com.yourname.radaraddon.ordnance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;

import java.util.HashMap;
import java.util.Map;

/**
 * 一级转台结构上的二级锚。必须顶层类。
 */
public final class OrdinanceTelNestHub {

	public static final int KIND_TEL = 1;
	public static final int KIND_CBC_MOUNT = 2;
	public static final int KIND_CBC_FIXED = 3;
	/** Telescopic boom tip (PL-011): the next level slides along the boom (face) instead of turning; never an aim axis. */
	public static final int KIND_BOOM = 4;
	/** Boom luff hinge (PL-011): a turning level about a horizontal axis that the aim never drives. */
	public static final int KIND_LUFF = 5;
	/**
	 * Boom head with a crane hook right below it (BOOM-3): the next level hangs plumb under the head on the hoist rope;
	 * the cut face is DOWN but it is never an aim axis.
	 */
	public static final int KIND_HOIST = 6;

	public final int kind;
	public final BlockPos worldPos;
	public final BlockPos localPos;
	public final Direction face;
	public final CompoundTag nbt;
	public final Map<BlockPos, StructureBlockInfo> peeled = new HashMap<>();
	public final Map<BlockPos, BlockEntity> peeledBE = new HashMap<>();
	public AbstractMountedCannonContraption cbc;

	public OrdinanceTelNestHub(int kind, BlockPos worldPos, BlockPos localPos, Direction face, CompoundTag nbt) {
		this.kind = kind;
		this.worldPos = worldPos.immutable();
		this.localPos = localPos.immutable();
		this.face = face;
		this.nbt = nbt == null ? new CompoundTag() : nbt.copy();
	}

	public boolean yawAxis() {
		return kind != KIND_BOOM && kind != KIND_HOIST && face != null && face.getAxis() == Direction.Axis.Y;
	}
}
