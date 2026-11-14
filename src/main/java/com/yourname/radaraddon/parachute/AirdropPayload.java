package com.yourname.radaraddon.parachute;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/**
 * PC-2 what an airdrop carries: one packed block (a chest, trapped chest or barrel) with its block entity's own tag, or
 * - under the heavy cluster of three canopies - both halves of a double chest, the second at ({@link #dx}, {@link #dz})
 * from the first, exactly as they stood (put down again as they were, no turning); the canopies' colour and count.
 * Saved the same way in the crate item and the falling crate. Top-level class.
 */
public final class AirdropPayload {
	public final BlockState state;
	@Nullable
	public final CompoundTag data;
	@Nullable
	public final BlockState state2;
	@Nullable
	public final CompoundTag data2;
	public final int dx, dz, color, canopies;

	public AirdropPayload(BlockState state, @Nullable CompoundTag data, @Nullable BlockState state2, @Nullable CompoundTag data2, int dx, int dz,
			int color, int canopies) {
		this.state = state;
		this.data = data;
		this.state2 = state2;
		this.data2 = data2;
		this.dx = state2 == null ? 0 : dx;
		this.dz = state2 == null ? 0 : dz;
		this.color = color & 0xFFFFFF;
		this.canopies = canopies >= RoundShape.CLUSTER ? RoundShape.CLUSTER : 1;
	}

	public boolean pair() {
		return state2 != null;
	}

	public void write(CompoundTag tag) {
		tag.put("Block", NbtUtils.writeBlockState(state));
		if (data != null) {
			tag.put("Data", data);
		}
		if (state2 != null) {
			tag.put("Block2", NbtUtils.writeBlockState(state2));
			if (data2 != null) {
				tag.put("Data2", data2);
			}
			tag.putInt("Dx", dx);
			tag.putInt("Dz", dz);
		}
		tag.putInt("Color", color);
		tag.putInt("Canopies", canopies);
	}

	public static AirdropPayload read(CompoundTag tag, HolderGetter<Block> blocks) {
		BlockState s = tag.contains("Block") ? NbtUtils.readBlockState(blocks, tag.getCompound("Block")) : Blocks.CHEST.defaultBlockState();
		BlockState s2 = tag.contains("Block2") ? NbtUtils.readBlockState(blocks, tag.getCompound("Block2")) : null;
		return new AirdropPayload(s, tag.contains("Data") ? tag.getCompound("Data").copy() : null, s2,
				tag.contains("Data2") ? tag.getCompound("Data2").copy() : null, tag.getInt("Dx"), tag.getInt("Dz"),
				tag.contains("Color") ? tag.getInt("Color") : AirdropCrateEntity.DEFAULT_COLOR, Math.max(1, tag.getInt("Canopies")));
	}

	/** Every spot it needs with its first block at {@code pos} is free to fill, and stands on what {@code ground} accepts. */
	public boolean fits(Level level, BlockPos pos, Predicate<BlockPos> ground) {
		if (!level.getBlockState(pos).canBeReplaced() || !ground.test(pos)) {
			return false;
		}
		BlockPos p2 = pos.offset(dx, 0, dz);
		return !pair() || level.getBlockState(p2).canBeReplaced() && ground.test(p2);
	}

	/** Puts it down with its first block at {@code pos}: both halves of a pair as they stood, contents and all. */
	public void place(Level level, BlockPos pos) {
		placeOne(level, pos, state, data);
		if (state2 != null) {
			placeOne(level, pos.offset(dx, 0, dz), state2, data2);
		}
	}

	/** One block with its contents (waterlogged if it goes into water). */
	static void placeOne(Level level, BlockPos pos, BlockState state, @Nullable CompoundTag blockData) {
		BlockState put = state;
		if (put.hasProperty(BlockStateProperties.WATERLOGGED)) {
			put = put.setValue(BlockStateProperties.WATERLOGGED, level.getFluidState(pos).getType() == Fluids.WATER);
		}
		level.setBlock(pos, put, 3);
		BlockEntity be = level.getBlockEntity(pos);
		if (be != null && blockData != null) {
			be.load(blockData);
			be.setChanged();
		}
	}
}
