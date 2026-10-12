package com.yourname.radaraddon.wingman;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.render.ContraptionLighter;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.tuple.Pair;

import java.util.List;

/**
 * 自由飞行的僚机组装件。不要挂 CBC {@code PitchOrientedContraptionEntity}。
 */
public class LoyalWingmanContraption extends Contraption {

	@Override
	public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
		return false;
	}

	@Override
	public boolean canBeStabilized(Direction facing, BlockPos localPos) {
		return false;
	}

	@Override
	public ContraptionType getType() {
		return RadarAddonContraptionTypes.LOYAL_WINGMAN;
	}

	@Override
	public ContraptionLighter<?> makeLighter() {
		return new WingmanContraptionLighter(this);
	}

	/**
	 * 从世界坐标拷贝方块。机头旋到本地 +Z（南），飞行实体只按偏航转，避免再叠一次 {@code initialYaw} 把整机拧歪。
	 * 方块实体用 NBT 副本，不把世界 BE 实例塞进组装件（清块会 {@code setRemoved}）。
	 */
	public boolean fillFromWorld(Level level, BlockPos origin, List<BlockPos> worldPositions,
			List<AABB> glueWorld, Direction nose) {
		if (level == null || origin == null || worldPositions == null || worldPositions.isEmpty()) {
			return false;
		}
		this.anchor = origin.immutable();
		this.getBlocks().clear();
		this.presentBlockEntities.clear();
		this.superglue.clear();
		Direction facing = nose != null && nose.getAxis().isHorizontal() ? nose : Direction.SOUTH;
		StructureTransform st = transformFacingToSouth(facing);
		for (BlockPos worldPos : worldPositions) {
			if (worldPos == null) continue;
			Pair<StructureBlockInfo, BlockEntity> raw;
			try {
				raw = this.capture(level, worldPos);
			} catch (Throwable t) {
				continue;
			}
			if (raw == null || raw.getLeft() == null) continue;
			StructureBlockInfo captured = raw.getLeft();
			BlockState state = captured.state();
			if (state == null || state.isAir()) continue;
			CompoundTag nbt = captured.nbt() == null ? null : captured.nbt().copy();
			BlockPos local = worldPos.subtract(origin);
			if (st != null) {
				local = st.applyWithoutOffset(local);
				state = st.apply(state);
			}
			if (nbt != null) {
				nbt.remove("x");
				nbt.remove("y");
				nbt.remove("z");
			}
			BlockEntity copy = nbt == null ? null : BlockEntity.loadStatic(local, state, nbt);
			if (copy != null) {
				copy.setLevel(level);
				if (st != null) {
					try {
						st.apply(copy);
					} catch (Throwable ignored) {
					}
				}
			}
			StructureBlockInfo localInfo = new StructureBlockInfo(origin.offset(local), state, nbt);
			try {
				this.addBlock(origin.offset(local), Pair.of(localInfo, copy));
			} catch (Throwable t) {
				this.getBlocks().put(local, new StructureBlockInfo(local, state, nbt));
				if (copy != null) {
					this.presentBlockEntities.put(local, copy);
				}
			}
		}
		if (this.getBlocks().isEmpty()) {
			return false;
		}
		if (glueWorld != null) {
			double ox = origin.getX();
			double oy = origin.getY();
			double oz = origin.getZ();
			for (AABB box : glueWorld) {
				if (box == null) continue;
				AABB localBox = box.move(-ox, -oy, -oz);
				if (st != null) {
					localBox = transformAabb(st, localBox);
				}
				this.superglue.add(localBox);
			}
		}
		this.bounds = boundsOf(this);
		try {
			this.startMoving(level);
		} catch (Throwable ignored) {
		}
		return true;
	}

	/** 兼容旧调用：不旋朝向。 */
	public boolean fillFromWorld(Level level, BlockPos origin, List<BlockPos> worldPositions, List<AABB> glueWorld) {
		return fillFromWorld(level, origin, worldPositions, glueWorld, Direction.SOUTH);
	}

	static StructureTransform transformFacingToSouth(Direction facing) {
		if (facing == null || facing == Direction.SOUTH || facing.getAxis().isVertical()) {
			return null;
		}
		Rotation rot = switch (facing) {
			case EAST -> Rotation.CLOCKWISE_90;
			case WEST -> Rotation.COUNTERCLOCKWISE_90;
			case NORTH -> Rotation.CLOCKWISE_180;
			default -> Rotation.NONE;
		};
		if (rot == Rotation.NONE) return null;
		return new StructureTransform(BlockPos.ZERO, Direction.Axis.Y, rot, Mirror.NONE);
	}

	/** 离架时把机头旋到 +Z；着舰写回船坞要转回去，offset 用捕获原点。 */
	static StructureTransform restoreToOrigin(BlockPos origin, Direction nose) {
		BlockPos off = origin == null ? BlockPos.ZERO : origin.immutable();
		if (nose == null || nose == Direction.SOUTH || nose.getAxis().isVertical()) {
			return new StructureTransform(off, Direction.Axis.Y, Rotation.NONE, Mirror.NONE);
		}
		Rotation rot = switch (nose) {
			case EAST -> Rotation.COUNTERCLOCKWISE_90;
			case WEST -> Rotation.CLOCKWISE_90;
			case NORTH -> Rotation.CLOCKWISE_180;
			default -> Rotation.NONE;
		};
		return new StructureTransform(off, Direction.Axis.Y, rot, Mirror.NONE);
	}

	private static AABB transformAabb(StructureTransform st, AABB box) {
		double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < 8; i++) {
			double x = (i & 1) == 0 ? box.minX : box.maxX;
			double y = (i & 2) == 0 ? box.minY : box.maxY;
			double z = (i & 4) == 0 ? box.minZ : box.maxZ;
			Vec3 t = st.applyWithoutOffset(new Vec3(x, y, z));
			if (t == null) continue;
			minX = Math.min(minX, t.x);
			minY = Math.min(minY, t.y);
			minZ = Math.min(minZ, t.z);
			maxX = Math.max(maxX, t.x);
			maxY = Math.max(maxY, t.y);
			maxZ = Math.max(maxZ, t.z);
		}
		if (!(maxX >= minX && maxY >= minY && maxZ >= minZ)) return box;
		return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
	}

	private static AABB boundsOf(Contraption contraption) {
		AABB bb = null;
		for (BlockPos p : contraption.getBlocks().keySet()) {
			AABB cell = new AABB(p);
			bb = bb == null ? cell : bb.minmax(cell);
		}
		return bb == null ? new AABB(BlockPos.ZERO) : bb.inflate(0.05);
	}
}
