package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 巨炮弹穿一层按命中面法向打 3×3。顶层类，禁止内部类型。
 */
public final class NavalShellBreach {

	private NavalShellBreach() {}

	public static void punchLayers(Level level, BlockPos first, Direction hitFace, int layers) {
		if (first == null || hitFace == null) {
			return;
		}
		int n = Math.max(0, Math.min(5, layers));
		Direction inward = hitFace.getOpposite();
		for (int i = 0; i < n; i++) {
			punchLayer(level, first.relative(inward, i), hitFace);
		}
	}

	public static void punchLayer(Level level, BlockPos center, Direction face) {
		if (level == null || level.isClientSide() || center == null || face == null) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		Direction.Axis axis = face.getAxis();
		for (int a = -1; a <= 1; a++) {
			for (int b = -1; b <= 1; b++) {
				clearIfBreakable(level, offsetOnPlane(center, axis, a, b));
			}
		}
	}

	private static BlockPos offsetOnPlane(BlockPos center, Direction.Axis axis, int a, int b) {
		if (axis == Direction.Axis.X) {
			return center.offset(0, a, b);
		}
		if (axis == Direction.Axis.Y) {
			return center.offset(a, 0, b);
		}
		return center.offset(a, b, 0);
	}

	private static void clearIfBreakable(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (com.yourname.radaraddon.munitions.WeaponSolids.passesThrough(state)) {
			return;
		}
		if (state.getDestroySpeed(level, pos) < 0.0F) {
			return;
		}
		if (state.is(RadarAddonMod.AMMO_MAGAZINE.get())) {
			com.yourname.radaraddon.magazine.MagazineBreakCause.markAp(pos);
		}
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), 11);
	}
}
