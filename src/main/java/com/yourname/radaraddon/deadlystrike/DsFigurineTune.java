package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** 手办底座显隐，以及扳手按像素挪动模型。独立顶层类。 */
public final class DsFigurineTune {

	public static final int MIN = -16;
	public static final int MAX = 16;

	private DsFigurineTune() {
	}

	public static int clampPx(int px) {
		return Mth.clamp(px, MIN, MAX);
	}

	public static void toggleBase(Level level, BlockPos pos, @Nullable Player player) {
		if (!live(level, pos)) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof DsFigurineBlock) || !state.hasProperty(DsFigurineBlock.BASE)) {
			return;
		}
		boolean show = !state.getValue(DsFigurineBlock.BASE);
		level.setBlock(pos, state.setValue(DsFigurineBlock.BASE, show), 3);
		if (player != null) {
			player.displayClientMessage(Component.literal(show ? "手办底座：显示" : "手办底座：隐藏"), true);
		}
		level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.4F, show ? 1.2F : 0.8F);
	}

	public static void nudge(Level level, BlockPos pos, Direction face, boolean reverse, @Nullable Player player) {
		if (!live(level, pos) || face == null) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof DsFigurineBlock)) {
			return;
		}
		BlockEntity raw = level.getBlockEntity(pos);
		if (!(raw instanceof DsFigurineBlockEntity be)) {
			return;
		}
		int step = reverse ? -1 : 1;
		int nx = clampPx(be.nudgeX + face.getStepX() * step);
		int ny = clampPx(be.nudgeY + face.getStepY() * step);
		int nz = clampPx(be.nudgeZ + face.getStepZ() * step);
		if (nx == be.nudgeX && ny == be.nudgeY && nz == be.nudgeZ) {
			return;
		}
		be.nudgeX = nx;
		be.nudgeY = ny;
		be.nudgeZ = nz;
		be.setChanged();
		level.sendBlockUpdated(pos, state, state, 3);
		if (player != null) {
			player.displayClientMessage(Component.literal("手办 §fX " + nx + "  Y " + ny + "  Z " + nz + " §7px"), true);
		}
		level.playSound(null, pos, SoundEvents.ITEM_FRAME_ROTATE_ITEM, SoundSource.BLOCKS, 0.4F, 1.2F);
	}

	private static boolean live(Level level, BlockPos pos) {
		return level != null && pos != null && VS2ReflectionHelper.isLiveMinecraftLevel(level);
	}
}
